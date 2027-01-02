package main

import (
	"context"
	"crypto/sha256"
	"encoding/json"
	"fmt"
	"net"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"slices"
	"strings"
	"sync/atomic"
	"syscall"
	"testing"
	"time"

	"github.com/coder/websocket"

	"github.com/0mega24/geode/server/internal/bus"
	"github.com/0mega24/geode/server/internal/jobs"
	"github.com/0mega24/geode/server/internal/party"
	"github.com/0mega24/geode/server/internal/pg"
	"github.com/0mega24/geode/server/internal/pgtest"
	"github.com/0mega24/geode/server/internal/q"
)

const (
	isServer = "GEODE_TEST_IS_SERVER"
	badJob   = "GEODE_TEST_BAD_JOB"
)

// TestMain makes the test program the server itself when a test starts it again, so a test can kill one and look at it.
func TestMain(m *testing.M) {
	if os.Getenv(isServer) == "" {
		os.Exit(m.Run())
	}
	bad := badJobs[os.Getenv(badJob)]
	if bad == nil {
		main()
		return
	}
	silent = time.Second
	if !slices.Contains(os.Args, "jobs") {
		main()
		return
	}
	take := func(context.Context, string) error { return nil }
	if err := doJobs(context.Background(), []jobs.Job{{Name: "bad", Do: bad}}, take); err != nil {
		panic(err)
	}
}

var badJobs = map[string]func(context.Context) error{
	"crashes": func(context.Context) error {
		go func() { panic("on a goroutine, where nothing catches it") }()
		select {}
	},
	"fills its memory": func(context.Context) error {
		if err := syscall.Setrlimit(syscall.RLIMIT_AS, &syscall.Rlimit{Cur: 1 << 30, Max: 1 << 30}); err != nil {
			panic(err)
		}
		for all := [][]byte{}; ; {
			all = append(all, make([]byte, 64<<20))
		}
	},
	"hangs": func(context.Context) error { select {} },
}

func account(n int) string { return fmt.Sprintf("00000000-0000-4000-8000-%012d", n) }

// server is a process of its own. What it would ask on the internet goes to a closed door on this PC.
type server struct {
	t       testing.TB
	db      string
	home    string
	players string
	log     string // a file
	process *os.Process
	env     []string
}

func startServer(tb testing.TB, players int, settings ...string) *server {
	tb.Helper()
	ids := make([]string, players)
	for n := range ids {
		ids[n] = account(n)
	}
	dir := tb.TempDir()
	secret := filepath.Join(dir, "token")
	if err := os.WriteFile(secret, []byte(strings.Repeat("test-", 8)), 0o600); err != nil {
		tb.Fatal(err)
	}
	home, open := freeAddress(tb), freeAddress(tb)
	s := &server{t: tb, db: pgtest.New(tb), home: "http://" + home, players: "http://" + open, log: filepath.Join(dir, "log")}
	s.env = append(os.Environ(), isServer+"=1", "GEODE_DB="+s.db, "GEODE_TOKEN_FILE="+secret,
		"GEODE_LISTEN_HOME="+home, "GEODE_LISTEN_PLAYERS="+open, "GEODE_ADDRESS="+open, "GEODE_PROXIES=127.0.0.1/32",
		"GEODE_PLAYERS="+strings.Join(ids, " "), "HTTPS_PROXY=http://127.0.0.1:1")
	s.env = append(s.env, settings...)
	cmd := s.command()
	if err := cmd.Start(); err != nil {
		tb.Fatal(err)
	}
	s.process = cmd.Process
	tb.Cleanup(func() {
		_ = cmd.Process.Kill()
		_ = cmd.Wait()
		if tb.Failed() {
			tb.Log(s.logged())
		}
	})
	eventually(tb, "the server listens", func() bool {
		answer, err := http.Get(s.players + "/healthz")
		if err != nil {
			return false
		}
		answer.Body.Close()
		return answer.StatusCode == http.StatusNotFound // what there is for the owner is not for strangers
	})
	return s
}

func (s *server) command(args ...string) *exec.Cmd {
	s.t.Helper()
	log, err := os.OpenFile(s.log, os.O_CREATE|os.O_APPEND|os.O_WRONLY, 0o600)
	if err != nil {
		s.t.Fatal(err)
	}
	s.t.Cleanup(func() { _ = log.Close() })
	cmd := exec.Command(os.Args[0], args...)
	cmd.Stderr, cmd.Env = log, s.env
	return cmd
}

func (s *server) logged() string {
	text, err := os.ReadFile(s.log)
	if err != nil {
		s.t.Fatal(err)
	}
	return string(text)
}

func freeAddress(tb testing.TB) string {
	tb.Helper()
	l, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		tb.Fatal(err)
	}
	defer l.Close()
	return l.Addr().String()
}

// player is a game with a token that is in the database already, as a sign-in has limits and tests of its own.
type player struct {
	s     *server
	id    string
	token string
	home  string
	run   string
	party []string
	heard func(from string, f party.Fact)
	conn  *websocket.Conn
	lost  atomic.Int32 // lines that ended
}

// header says who it is, and that each player calls from a home of their own.
func (p *player) header() http.Header {
	return http.Header{"Authorization": {"Bearer " + p.token}, "X-Forwarded-For": {p.home}}
}

// signedIn gives players in parties of so many.
func (s *server) signedIn(count, each int) []*player {
	s.t.Helper()
	pool := pgtest.As(s.t, s.db, pg.Players)
	all := make([]*player, count)
	for n := range all {
		first := n / each * each
		p := &player{s: s, id: account(n), token: fmt.Sprintf("token-%d", n), home: fmt.Sprintf("10.1.%d.%d", n/250, n%250+1), run: fmt.Sprintf("m%d", first)}
		for other := range each {
			p.party = append(p.party, account(first+other))
		}
		hash := sha256.Sum256([]byte(p.token))
		err := q.New(pool).SetToken(s.t.Context(), q.SetTokenParams{
			Account: p.id, Hash: hash[:], Until: time.Now().Add(time.Hour),
		})
		if err != nil {
			s.t.Fatal(err)
		}
		all[n] = p
	}
	return all
}

// connect opens the line, and hears until it ends.
func (p *player) connect(ctx context.Context) (ended func()) {
	p.s.t.Helper()
	conn, _, err := websocket.Dial(ctx, p.s.players+"/v1/bus", &websocket.DialOptions{
		HTTPHeader: p.header(),
	})
	if err != nil {
		p.s.t.Fatal(err)
	}
	p.conn = conn
	over := make(chan struct{})
	go func() {
		defer close(over)
		for {
			_, text, err := conn.Read(ctx)
			if err != nil {
				p.lost.Add(1)
				return
			}
			var e bus.Event
			var told party.Told
			if json.Unmarshal(text, &e) != nil || e.Kind != "fact" || json.Unmarshal(e.Data, &told) != nil || e.From == p.id {
				continue
			}
			for _, f := range told.Facts {
				p.heard(e.From, f)
			}
		}
	}()
	p.say("here", "party", party.Here{Server: p.run, Party: p.party}) //nolint:contextcheck // the test ends each line itself
	return func() { <-over }
}

func (p *player) say(topic, kind string, data any) {
	text, err := json.Marshal(map[string]any{"v": bus.Version, "topic": topic, "kind": kind, "data": data})
	if err == nil {
		err = p.conn.Write(p.s.t.Context(), websocket.MessageText, text)
	}
	if err != nil {
		p.s.t.Error(err)
	}
}

func (p *player) see(f party.Fact) { p.say("party", "fact", party.Seen{Facts: []party.Fact{f}}) }

// secret is another fact for each n up to 23.
func secretFact(n int) party.Fact {
	room := []string{"Cathedral", "Layers", "Waterfall"}[n/8]
	return party.Fact{Scope: "dungeon", Kind: "secret", Key: fmt.Sprintf("%s/%d", room, n%8+1), Value: 1}
}

// Two play while the jobs of the server die again and again. Each fact arrives and no line breaks.
func TestPlayersDoNotNoticeABadJob(t *testing.T) {
	for what, sign := range map[string]string{
		"crashes": "where nothing catches it", "fills its memory": "out of memory|address space", "hangs": "no sign of life",
	} {
		t.Run(what, func(t *testing.T) {
			t.Parallel()
			s := startServer(t, 2, badJob+"="+what)
			two := s.signedIn(2, 2)
			heard := make(chan party.Fact, 100)
			for _, p := range two {
				p.heard = func(_ string, f party.Fact) { heard <- f }
			}
			ctx, stop := context.WithCancel(t.Context())
			for _, p := range two {
				defer p.connect(ctx)()
			}
			defer stop()
			n := 0
			for ; strings.Count(s.logged(), "a child ended") < 2; n++ {
				if n == 24 {
					t.Fatal("the jobs did not die twice")
				}
				two[n%2].see(secretFact(n))
				select {
				case f := <-heard:
					if f != secretFact(n) {
						t.Errorf("heard %v, want %v", f, secretFact(n))
					}
				case <-time.After(10 * time.Second):
					t.Fatal("not heard:", secretFact(n))
				}
				time.Sleep(200 * time.Millisecond)
			}
			if got := two[0].lost.Load() + two[1].lost.Load(); got != 0 {
				t.Errorf("%d lines broke", got)
			}
			if !regexp.MustCompile(sign).MatchString(s.logged()) {
				t.Errorf("the jobs died of something else, not %q", sign)
			}
		})
	}
}

// What is killed hard leaves no jobs behind.
func TestTheJobsEndWithTheServer(t *testing.T) {
	s := startServer(t, 1)
	children := func() string {
		text, _ := os.ReadFile(fmt.Sprintf("/proc/%d/task/%d/children", s.process.Pid, s.process.Pid))
		tasks, _ := filepath.Glob(fmt.Sprintf("/proc/%d/task/*/children", s.process.Pid))
		for _, task := range tasks {
			more, _ := os.ReadFile(task)
			text = append(text, more...)
		}
		return strings.TrimSpace(string(text))
	}
	eventually(t, "the jobs run", func() bool { return children() != "" })
	child := strings.Fields(children())[0]
	if err := s.process.Kill(); err != nil {
		t.Fatal(err)
	}
	eventually(t, "the jobs are gone", func() bool {
		status, err := os.ReadFile("/proc/" + child + "/status")
		return err != nil || strings.Contains(string(status), "State:\tZ")
	})
}

func eventually(tb testing.TB, what string, is func() bool) {
	tb.Helper()
	for end := time.Now().Add(30 * time.Second); !is(); time.Sleep(5 * time.Millisecond) {
		if time.Now().After(end) {
			tb.Fatal("not in 30 seconds: ", what)
		}
	}
}
