package main

import (
	"context"
	"fmt"
	"math/rand/v2"
	"os"
	"slices"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/0mega24/geode/server/internal/party"
)

const (
	loadPlayers = 1000
	loadEach    = 20 // messages of one player, one a second as the mod sends them
	loadParty   = 5
)

// BenchmarkLoad has 1,000 players in parties of 5 with a line each to a server of its own, over TCP. It reports how long
// a fact takes from one game to another, and what the server needed for it.
func BenchmarkLoad(b *testing.B) {
	for b.Loop() {
		load(b)
	}
}

func load(b *testing.B) {
	b.Helper()
	s := startServer(b, loadPlayers)
	all := s.signedIn(loadPlayers, loadParty)
	var sent sync.Map // who and what, with the time
	var lock sync.Mutex
	var took []time.Duration
	ctx, stop := context.WithCancel(b.Context())
	defer stop()
	var open, lines sync.WaitGroup
	for _, p := range all {
		p.heard = func(from string, f party.Fact) {
			if at, is := sent.Load(from + f.Key); is {
				lock.Lock()
				took = append(took, time.Since(at.(time.Time)))
				lock.Unlock()
			}
		}
		open.Add(1)
		lines.Go(func() { p.listen(ctx, open.Done) })
	}
	open.Wait()

	var talk sync.WaitGroup
	for _, p := range all {
		talk.Go(func() {
			p.say()
			time.Sleep(time.Second + rand.N(time.Second))
			for i := range loadEach {
				f := secretFact(i)
				sent.Store(p.id+f.Key, time.Now())
				p.say(f)
				time.Sleep(time.Second)
			}
		})
	}
	talk.Wait()
	eventually(b, "all facts arrive", func() bool {
		lock.Lock()
		defer lock.Unlock()
		return len(took) >= loadPlayers*loadEach*(loadParty-1)
	})
	memory, cpu := s.needed()
	stop()
	lines.Wait()

	slices.Sort(took)
	at := func(part float64) float64 { return took[int(part*float64(len(took)-1))].Seconds() * 1000 }
	b.ReportMetric(at(0.5), "ms-half")
	b.ReportMetric(at(0.99), "ms-99%")
	b.ReportMetric(at(1), "ms-longest")
	b.ReportMetric(memory, "MB-most")
	b.ReportMetric(cpu, "cpu-seconds")
	b.ReportMetric(0, "ns/op")
}

// needed is the most memory that the server had, in MB, and its seconds of processor time. The jobs are not in it.
func (s *server) needed() (memory, cpu float64) {
	s.t.Helper()
	read := func(name string) string {
		text, err := os.ReadFile(fmt.Sprintf("/proc/%d/%s", s.process.Pid, name))
		if err != nil {
			s.t.Fatal(err)
		}
		return string(text)
	}
	_, most, _ := strings.Cut(read("status"), "VmHWM:")
	_, times, _ := strings.Cut(read("stat"), ") ")
	fields := strings.Fields(times)
	var user, system float64
	if _, err := fmt.Sscan(strings.Fields(most)[0]+" "+fields[11]+" "+fields[12], &memory, &user, &system); err != nil {
		s.t.Fatal(err)
	}
	return memory / 1024, (user + system) / 100
}
