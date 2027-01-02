package api

import (
	"bufio"
	"context"
	"encoding/json"
	"fmt"
	"maps"
	"math/rand/v2"
	"net"
	"net/http"
	"net/http/httptest"
	"slices"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/0mega24/geode/server/internal/login"
	"github.com/0mega24/geode/server/internal/party"
	"github.com/0mega24/geode/server/internal/pg"
	"github.com/0mega24/geode/server/internal/pgtest"
	"github.com/0mega24/geode/server/internal/q"
	"github.com/0mega24/geode/server/internal/shared"
)

func playerID(n int) string { return fmt.Sprintf("00000000-0000-4000-8000-%012d", n) }

// shortLimit is for a whole answer. Only the test of the long answer has it: a busy machine needs longer for any.
const shortLimit = 300 * time.Millisecond

func start(t *testing.T, players int) string {
	t.Helper()
	url, _ := startBoth(t, players)
	return url
}

// startBoth is the real server on localhost, at one address with limits like the real ones and at one with shortLimit.
// Its Mojang says yes to everybody: player 3 is called P3.
func startBoth(t *testing.T, players int) (url, short string) {
	t.Helper()
	mojang := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var n int
		_, _ = fmt.Sscanf(r.FormValue("username"), "P%d", &n)
		_, _ = fmt.Fprintf(w, `{"id":%q}`, strings.ReplaceAll(playerID(n), "-", ""))
	}))
	t.Cleanup(mojang.Close)
	var list []string
	for n := range players {
		list = append(list, playerID(n))
	}
	pool := pgtest.As(t, pgtest.New(t), pg.Players)
	closing, end := context.WithCancel(context.Background())
	in := login.New(q.New(pool), []byte("key"), "geode.example", mojang.URL, list)
	h := (&Players{
		Pool: pool, Login: in, Party: party.New(), Shared: &shared.Service{Pool: pool, Plays: in.Plays}, Closing: closing,
	}).Handler()
	at := func(limit time.Duration) string {
		s := httptest.NewUnstartedServer(h)
		s.Config.ReadTimeout, s.Config.WriteTimeout = limit, limit
		s.Start()
		t.Cleanup(func() { end(); s.Close() })
		return s.URL
	}
	return at(30 * time.Second), at(shortLimit)
}

// game is a player with the memory of the mod: what they saw, what they were told.
type game struct {
	t      *testing.T
	url    string
	id     string
	token  string
	party  []string
	client *http.Client
	lock   sync.Mutex
	saw    map[string]int
	told   map[string]int
	from   map[string]bool
	breaks atomic.Int32 // how often the network was lost
}

func (g *game) ask(method, path, body string) (int, string) {
	r, err := http.NewRequestWithContext(g.t.Context(), method, g.url+path, strings.NewReader(body))
	if err != nil {
		g.t.Fatal(err)
	}
	r.Header.Set("Authorization", "Bearer "+g.token)
	answer, err := g.client.Do(r)
	if err != nil {
		return 0, err.Error()
	}
	defer answer.Body.Close()
	var text strings.Builder
	_, _ = bufio.NewReader(answer.Body).WriteTo(&text)
	return answer.StatusCode, text.String()
}

func join(t *testing.T, url string, n int, party []string) *game {
	t.Helper()
	g := &game{
		t: t, url: url, id: playerID(n), party: party, client: &http.Client{},
		saw: map[string]int{}, told: map[string]int{}, from: map[string]bool{},
	}
	var word struct{ Word string }
	_, text := g.ask("POST", "/v1/login", "")
	if err := json.Unmarshal([]byte(text), &word); err != nil {
		t.Fatal(err, text)
	}
	var token login.Token
	_, text = g.ask("POST", "/v1/login/check", fmt.Sprintf(`{"name":"P%d","id":%q,"word":%q}`, n, g.id, word.Word))
	if err := json.Unmarshal([]byte(text), &token); err != nil {
		t.Fatal(err, text)
	}
	g.token = token.Token
	return g
}

func (g *game) say(facts ...party.Fact) int {
	text, err := json.Marshal(party.Say{Schema: 1, Server: "m1", Party: g.party, Facts: append([]party.Fact{}, facts...)})
	if err != nil {
		g.t.Fatal(err)
	}
	status, _ := g.ask("POST", "/v1/party", string(text))
	return status
}

// see says a fact until the server has it, as a lost message is sent again. One that is refused never gets there.
func (g *game) see(f party.Fact) {
	g.lock.Lock()
	g.saw[f.Kind+" "+f.Key] = max(g.saw[f.Kind+" "+f.Key], f.Value)
	g.lock.Unlock()
	for g.t.Context().Err() == nil {
		switch status := g.say(f); status {
		case http.StatusNoContent:
			return
		case 0, http.StatusTooManyRequests:
			time.Sleep(5 * time.Millisecond)
		default:
			g.t.Errorf("%s says %v: %d", g.id, f, status)
			return
		}
	}
}

// listen comes back each time the line breaks.
func (g *game) listen(ctx context.Context) {
	for ctx.Err() == nil {
		r, _ := http.NewRequestWithContext(ctx, http.MethodGet, g.url+"/v1/party", nil)
		r.Header.Set("Authorization", "Bearer "+g.token)
		answer, err := g.client.Do(r)
		if err != nil {
			continue
		}
		lines := bufio.NewScanner(answer.Body)
		lines.Buffer(nil, 1<<20)
		for lines.Scan() {
			text, is := strings.CutPrefix(lines.Text(), "data: ")
			var told party.Told
			if !is || json.Unmarshal([]byte(text), &told) != nil {
				continue
			}
			g.lock.Lock()
			g.from[told.From] = true
			for _, f := range told.Facts {
				g.told[f.Kind+" "+f.Key] = max(g.told[f.Kind+" "+f.Key], f.Value)
			}
			g.lock.Unlock()
		}
		answer.Body.Close()
		g.breaks.Add(1)
	}
}

func (g *game) knows() map[string]int {
	g.lock.Lock()
	defer g.lock.Unlock()
	all := maps.Clone(g.told)
	for key, value := range g.saw {
		all[key] = max(all[key], value)
	}
	return all
}

// badLine waits a little before each read and breaks after some thousand bytes.
type badLine struct {
	net.Conn
	left atomic.Int64
}

func (c *badLine) Read(b []byte) (int, error) {
	n, err := c.Conn.Read(b)
	time.Sleep(rand.N(3 * time.Millisecond))
	if c.left.Add(-int64(n)) < 0 {
		c.Close()
		return 0, net.ErrClosed
	}
	return n, err
}

func badNetwork() *http.Client {
	return &http.Client{Transport: &http.Transport{
		DialContext: func(ctx context.Context, network, address string) (net.Conn, error) {
			c, err := (&net.Dialer{}).DialContext(ctx, network, address)
			if err != nil {
				return nil, err
			}
			line := &badLine{Conn: c}
			line.left.Store(500 + rand.Int64N(2500))
			return line, nil
		},
	}}
}

func eventually(t *testing.T, what string, is func() bool) {
	t.Helper()
	for end := time.Now().Add(30 * time.Second); !is(); time.Sleep(5 * time.Millisecond) {
		if time.Now().After(end) {
			t.Fatal("not in 30 seconds: ", what)
		}
	}
}

// Five in a party with a bad network, one of them with nonsense, and a stranger who names them all.
func TestFakeParty(t *testing.T) {
	url := start(t, 6)
	var five []string
	for n := range 5 {
		five = append(five, playerID(n))
	}
	ctx, stop := context.WithCancel(t.Context())
	defer stop()
	games := []*game{}
	for n := range 5 {
		games = append(games, join(t, url, n, five))
	}
	stranger := join(t, url, 5, append(slices.Clone(five), playerID(5)))
	for _, g := range games {
		g.client = badNetwork()
	}

	want := map[string]int{}
	var work, listeners sync.WaitGroup
	defer listeners.Wait()
	defer stop()
	for n, g := range append(slices.Clone(games), stranger) {
		listeners.Go(func() { g.listen(ctx) })
		facts := []party.Fact{{Scope: "dungeon", Kind: "found", Key: "Deathmite", Value: n + 1}}
		for i, room := range []string{"Altar", "Deathmite", "Cathedral"} {
			facts = append(facts, party.Fact{Scope: "dungeon", Kind: "secret", Key: fmt.Sprint(room, "/", (n+i)%4+1), Value: 1})
		}
		if g == stranger {
			facts = []party.Fact{{Scope: "dungeon", Kind: "secret", Key: "Altar/6", Value: 1}}
		} else {
			for _, f := range facts {
				want[f.Kind+" "+f.Key] = max(want[f.Kind+" "+f.Key], f.Value)
			}
		}
		work.Go(func() {
			for _, f := range facts {
				g.see(f)
				time.Sleep(rand.N(20 * time.Millisecond))
			}
		})
	}
	nonsense := &game{t: t, url: url, token: games[4].token, client: &http.Client{}}
	for name, c := range map[string]struct {
		body string
		want int
	}{
		"10 MB of text": {`{"schema":1,"server":"` + strings.Repeat("a", 10<<20) + `"}`, http.StatusRequestEntityTooLarge},
		"no JSON":       {`<script>`, http.StatusBadRequest},
		"21 facts":      {`{"schema":1,"server":"m1","party":[],"facts":[{}` + strings.Repeat(",{}", 20) + `]}`, http.StatusUnprocessableEntity},
	} {
		// The server may close the line before 10 MB are through; then there is no status.
		if got, text := nonsense.ask("POST", "/v1/party", c.body); got != c.want && got != 0 {
			t.Errorf("%s: %d %s", name, got, text)
		}
	}
	work.Wait()

	for n, g := range games {
		eventually(t, fmt.Sprintf("player %d knows all", n), func() bool { return maps.Equal(g.knows(), want) })
		t.Logf("player %d: %d facts, same as the others; lost the network %d times", n, len(g.knows()), g.breaks.Load())
	}
	stranger.lock.Lock()
	defer stranger.lock.Unlock()
	delete(stranger.from, stranger.id)
	if len(stranger.from) != 0 {
		t.Errorf("the stranger heard %v", slices.Collect(maps.Keys(stranger.from)))
	}
	t.Logf("stranger: heard %d players", len(stranger.from))
}

// What is the owner's is not at the address of the players, also not with the owner's token. Their own needs theirs.
func TestTokensStayApart(t *testing.T) {
	url := start(t, 1)
	player := join(t, url, 0, nil)
	owner := &game{t: t, url: url, token: token, client: player.client}
	nobody := &game{t: t, url: url, client: player.client}
	for _, route := range []string{
		"GET /", "GET /metrics", "POST /v1/events", "GET /v1/prices", "GET /v1/goals", "GET /v1/stock", "GET /v1/days",
		"GET /v1/progress", "GET /v1/patterns", "GET /v1/suggestions", "POST /v1/suggestions", "POST /v1/suggestions/1/accept",
	} {
		method, path, _ := strings.Cut(route, " ")
		for name, g := range map[string]*game{"player": player, "owner": owner} {
			if got, _ := g.ask(method, path, "{}"); got != http.StatusNotFound {
				t.Errorf("%s asks %s: %d", name, route, got)
			}
		}
	}
	for _, route := range []string{
		"GET /v1/party", "POST /v1/party", "DELETE /v1/login", "GET /v1/shared", "PUT /v1/shared/1", "DELETE /v1/shared/1",
		"PUT /v1/shared/1/me", "POST /v1/shared/1/me", "DELETE /v1/shared/1/me",
	} {
		method, path, _ := strings.Cut(route, " ")
		for name, g := range map[string]*game{"owner": owner, "nobody": nobody} {
			if got, _ := g.ask(method, path, "{}"); got != http.StatusUnauthorized {
				t.Errorf("%s asks %s: %d", name, route, got)
			}
		}
	}
	if got, _ := player.ask("DELETE", "/v1/login", ""); got != http.StatusNoContent {
		t.Error("signing out:", got)
	}
	if got := player.say(); got != http.StatusUnauthorized {
		t.Error("after signing out:", got)
	}
}

// The limits of the server for a whole answer do not cut the long one. A busy machine may break a line early, so what
// counts is that one line brings something new when it is twice as old as the limit. A line that is cut never does.
func TestTheLongAnswerIsNotCut(t *testing.T) {
	url, short := startBoth(t, 2)
	both := []string{playerID(0), playerID(1)}
	a, b := join(t, url, 0, both), join(t, url, 1, both)
	a.say()
	a.url = short
	ctx, stop := context.WithCancel(t.Context())
	var listener sync.WaitGroup
	defer listener.Wait()
	defer stop()
	listener.Go(func() { a.listen(ctx) })
	said := 0
	arrives := func() {
		b.see(party.Fact{Scope: "dungeon", Kind: "secret", Key: fmt.Sprint([]string{"Altar", "Deathmite", "Cathedral"}[said%3], "/", said/3+1), Value: 1})
		said++
		eventually(t, "the fact arrives", func() bool { return len(a.knows()) == said })
	}
	for range 9 {
		arrives()
		before := a.breaks.Load()
		time.Sleep(2 * shortLimit)
		arrives()
		if a.breaks.Load() == before {
			return
		}
	}
	t.Error("no line lived longer than the limit")
}
