package main

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"syscall"
	"testing"
	"time"

	"github.com/coder/websocket"

	"github.com/0mega24/geode/server/internal/bus"
	"github.com/0mega24/geode/server/internal/party"
	"github.com/0mega24/geode/server/internal/pg"
	"github.com/0mega24/geode/server/internal/pgtest"
)

// steady is a game that comes back by itself and says all again, as the mod does.
type steady struct {
	*player
	lock  sync.Mutex
	saw   []party.Fact
	knows map[string]bool
}

func (g *steady) play(ctx context.Context) {
	for ctx.Err() == nil {
		conn, _, err := websocket.Dial(ctx, g.s.players+"/v1/bus", &websocket.DialOptions{
			HTTPHeader: http.Header{"Authorization": {"Bearer " + g.token}},
		})
		if err != nil {
			time.Sleep(20 * time.Millisecond)
			continue
		}
		g.lock.Lock()
		g.conn = conn
		g.write(ctx, "here", "party", party.Here{Server: g.run, Party: g.party})
		for _, f := range g.saw {
			g.write(ctx, "party", "fact", party.Seen{Facts: []party.Fact{f}})
		}
		g.lock.Unlock()
		g.hear(ctx, conn)
		g.lost.Add(1)
	}
}

func (g *steady) hear(ctx context.Context, conn *websocket.Conn) {
	for {
		_, text, err := conn.Read(ctx)
		if err != nil {
			return
		}
		var e bus.Event
		var told party.Told
		if json.Unmarshal(text, &e) != nil || e.Kind != "fact" || json.Unmarshal(e.Data, &told) != nil {
			continue
		}
		g.lock.Lock()
		for _, f := range told.Facts {
			g.knows[f.Key] = true
		}
		g.lock.Unlock()
	}
}

// write may fail when the line has just ended; then all is said again over the next one.
func (g *steady) write(ctx context.Context, topic, kind string, data any) {
	text, _ := json.Marshal(map[string]any{"v": bus.Version, "topic": topic, "kind": kind, "data": data})
	_ = g.conn.Write(ctx, websocket.MessageText, text)
}

func (g *steady) sees(ctx context.Context, f party.Fact) {
	g.lock.Lock()
	defer g.lock.Unlock()
	g.saw = append(g.saw, f)
	g.knows[f.Key] = true
	g.write(ctx, "party", "fact", party.Seen{Facts: []party.Fact{f}})
}

func (g *steady) count() int {
	g.lock.Lock()
	defer g.lock.Unlock()
	return len(g.knows)
}

// systemd hears which process is the server.
func systemd(t *testing.T) (address string, server func() int) {
	t.Helper()
	address = filepath.Join(t.TempDir(), "notify")
	conn, err := net.ListenPacket("unixgram", address)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = conn.Close() })
	pids := make(chan int, 10)
	go func() {
		for text := make([]byte, 100); ; {
			n, _, err := conn.ReadFrom(text)
			if err != nil {
				return
			}
			var pid int
			if _, err := fmt.Sscanf(string(text[:n]), "MAINPID=%d", &pid); err == nil {
				t.Cleanup(func() { _ = syscall.Kill(pid, syscall.SIGKILL) })
				pids <- pid
			}
		}
	}()
	return address, func() int { return <-pids }
}

// Two play while the server is updated, and then set back. Each ends up with all that both saw, at each moment somebody
// answers, and no line ends but for the move.
func TestAnUpdateUnderTwoPlayers(t *testing.T) {
	address, newServer := systemd(t)
	s := startServer(t, 2, "NOTIFY_SOCKET="+address)
	ctx, stop := context.WithCancel(t.Context())
	var all sync.WaitGroup
	defer all.Wait()
	defer stop()
	two := make([]*steady, 2)
	for n, p := range s.signedIn(2, 2) {
		two[n] = &steady{player: p, knows: map[string]bool{}}
		all.Go(func() { two[n].play(ctx) })
	}
	refused := 0
	all.Go(func() {
		asks := http.Client{Transport: &http.Transport{DisableKeepAlives: true}}
		for ctx.Err() == nil {
			answer, err := asks.Get(s.players + "/healthz")
			if errors.Is(err, syscall.ECONNREFUSED) {
				refused++
			}
			if err == nil {
				_ = answer.Body.Close()
			}
			time.Sleep(time.Millisecond)
		}
	})
	said := 0
	talk := func(until func() bool) {
		for end := time.Now().Add(20 * time.Second); !until(); time.Sleep(100 * time.Millisecond) {
			if time.Now().After(end) {
				t.Fatal("not in 20 seconds; the players know ", two[0].count(), two[1].count(), " of ", said)
			}
			if said < 24 {
				two[said%2].sees(ctx, secretFact(said))
				said++
			}
		}
	}
	bothKnow := func() bool { return two[0].count() == said && two[1].count() == said }
	lost := func() int32 { return two[0].lost.Load() + two[1].lost.Load() }

	running := s.process.Pid
	for move, what := range []string{"the update", "the way back"} {
		take := s.command("take-over")
		take.Env = append(take.Env, fmt.Sprintf("MAINPID=%d", running))
		if err := take.Run(); err != nil {
			t.Fatal(what, err)
		}
		old := running
		running = newServer()
		talk(func() bool { return lost() == int32(2*(move+1)) && bothKnow() })
		eventually(t, "the old server ends", func() bool { return !runs(old) })
		if !runs(running) {
			t.Fatal("no server after ", what)
		}
	}

	bad := s.command("take-over")
	bad.Env = append(bad.Env, fmt.Sprintf("MAINPID=%d", running), "GEODE_TOKEN_FILE=/nowhere")
	if err := bad.Run(); err == nil {
		t.Error("a version that does not start takes over")
	}
	talk(func() bool { return said == 24 && bothKnow() })
	if lost() != 4 || !runs(running) {
		t.Errorf("a bad version ended lines: %d, want 4", lost())
	}
	stop()
	all.Wait()
	if refused != 0 {
		t.Errorf("nobody listened %d times", refused)
	}
}

// runs is false for one that only waits to be collected.
func runs(pid int) bool {
	text, err := os.ReadFile(fmt.Sprintf("/proc/%d/status", pid))
	return err == nil && !strings.Contains(string(text), "State:\tZ")
}

// Of two servers only one does the jobs, and the other one goes on when it ends.
func TestOneDoesTheJobs(t *testing.T) {
	address := pgtest.New(t)
	first, second := pgtest.As(t, address, pg.Jobs), pgtest.As(t, address, pg.Jobs)
	turn, err := myTurn(t.Context(), first, func() { t.Error("the first one waits") })
	if err != nil {
		t.Fatal(err)
	}
	waits := make(chan bool, 100)
	done := make(chan error, 1)
	go func() {
		mine, err := myTurn(t.Context(), second, func() { waits <- true })
		if err == nil {
			mine.Release()
		}
		done <- err
	}()
	<-waits
	select {
	case err := <-done:
		t.Fatal("two do the jobs", err)
	case <-waits:
	}
	if err := turn.Conn().Close(t.Context()); err != nil {
		t.Fatal(err)
	}
	turn.Release()
	if err := <-done; err != nil {
		t.Error(err)
	}
}
