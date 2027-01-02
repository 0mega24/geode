package api

import (
	"bufio"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"maps"
	"math/rand/v2"
	"net"
	"net/http"
	"net/http/httptest"
	"os"
	"slices"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/coder/websocket"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/0mega24/geode/server/internal/bus"
	"github.com/0mega24/geode/server/internal/login"
	"github.com/0mega24/geode/server/internal/party"
	"github.com/0mega24/geode/server/internal/pg"
	"github.com/0mega24/geode/server/internal/pgtest"
	"github.com/0mega24/geode/server/internal/shared"
)

func playerID(n int) string { return fmt.Sprintf("00000000-0000-4000-8000-%012d", n) }

// shortLimit is for a whole answer. Only the test of the long answer has it: a busy machine needs longer for any.
const shortLimit = 300 * time.Millisecond

func TestMain(m *testing.M) {
	keepalive, silence = 300*time.Millisecond, 3*time.Second
	os.Exit(m.Run())
}

func start(t *testing.T, players int) string {
	t.Helper()
	url, _ := startBoth(t, players)
	return url
}

// startBoth is the real server on localhost, at one address with limits like the real ones and at one with shortLimit.
// Its Mojang says yes to everybody: player 3 is called P3.
func startBoth(t *testing.T, players int) (url, short string) {
	t.Helper()
	return startOn(t, pgtest.As(t, pgtest.New(t), pg.Players), players)
}

func startOn(t *testing.T, pool *pgxpool.Pool, players int) (url, short string) {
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
	closing, end := context.WithCancel(context.Background())
	in := login.New(pool, []byte("key"), "geode.example", mojang.URL, login.Plays(list, nil))
	lines := bus.New()
	h := (&Players{
		Pool: pool, Login: in, Proxies: []string{"127.0.0.1/32"}, Bus: lines, Party: party.New(lines.Wake), Shared: &shared.Service{Pool: pool, Plays: login.Plays(list, nil)}, Closing: closing, Moving: closing,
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
	site   bool // each id is a home of one site
	party  []string
	client *http.Client
	lock   sync.Mutex
	conn   *websocket.Conn
	saw    map[string]int
	told   map[string]int
	from   map[string]bool
	pings  []party.Ping
	goals  map[string]shared.View // with the reports that came before
	heard  atomic.Int32           // how often it was told of a goal
	said   chan bus.Event         // done, refused, later and ended
	breaks atomic.Int32           // how often the line was lost
}

// header has an address for each account, as each player calls from a home of their own.
func (g *game) header() http.Header {
	home := "192.0.2.1"
	if g.id != "" {
		home = "2001:db8:" + g.id[len(g.id)-4:] + "::1"
	}
	if g.site {
		home = "2001:db8:1:" + g.id + "::1"
	}
	return http.Header{"Authorization": {"Bearer " + g.token}, "X-Forwarded-For": {home}}
}

func (g *game) ask(method, path, body string) (int, string) {
	r, err := http.NewRequestWithContext(g.t.Context(), method, g.url+path, strings.NewReader(body))
	if err != nil {
		g.t.Fatal(err)
	}
	r.Header = g.header()
	answer, err := g.client.Do(r)
	if err != nil {
		return 0, err.Error()
	}
	defer answer.Body.Close()
	var text strings.Builder
	_, _ = bufio.NewReader(answer.Body).WriteTo(&text)
	return answer.StatusCode, text.String()
}

func (g *game) dial(ctx context.Context) (*websocket.Conn, *http.Response, error) {
	conn, answer, err := websocket.Dial(ctx, g.url+"/v1/bus", &websocket.DialOptions{
		HTTPClient: g.client, HTTPHeader: g.header(),
	})
	if err == nil {
		conn.SetReadLimit(1 << 20)
	}
	return conn, answer, err
}

func join(t *testing.T, url string, n int, party []string) *game {
	t.Helper()
	g := &game{
		t: t, url: url, id: playerID(n), party: party, client: &http.Client{},
		saw: map[string]int{}, told: map[string]int{}, from: map[string]bool{}, goals: map[string]shared.View{},
		said: make(chan bus.Event, 1000),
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

func data(t *testing.T, value any) json.RawMessage {
	t.Helper()
	text, err := json.Marshal(value)
	if err != nil {
		t.Fatal(err)
	}
	return text
}

func (g *game) here() bus.Event {
	return bus.Event{V: 1, Topic: "here", Kind: "party", Data: data(g.t, party.Here{Server: "m1", Party: append([]string{}, g.party...)})}
}

func saw(t *testing.T, facts ...party.Fact) bus.Event {
	t.Helper()
	return bus.Event{V: 1, Topic: "party", Kind: "fact", Data: data(t, party.Seen{Facts: facts})}
}

// say sends it over the line that is there now. It may get lost, as on a real line.
func (g *game) say(events ...bus.Event) {
	g.lock.Lock()
	conn := g.conn
	g.lock.Unlock()
	if conn == nil {
		return
	}
	for _, e := range events {
		_ = conn.Write(g.t.Context(), websocket.MessageText, data(g.t, e))
	}
}

func (g *game) see(f party.Fact) {
	g.lock.Lock()
	g.saw[f.Kind+" "+f.Key] = max(g.saw[f.Kind+" "+f.Key], f.Value)
	g.lock.Unlock()
	g.say(saw(g.t, f))
}

// play comes back each time the line breaks, and says again where it is and what it saw, as the mod does.
func (g *game) play(ctx context.Context) {
	for ctx.Err() == nil {
		conn, _, err := g.dial(ctx)
		if err != nil {
			continue
		}
		g.lock.Lock()
		g.conn = conn
		again := []bus.Event{g.here()}
		for key, value := range g.saw {
			kind, name, _ := strings.Cut(key, " ")
			again = append(again, saw(g.t, party.Fact{Scope: "dungeon", Kind: kind, Key: name, Value: value}))
		}
		g.lock.Unlock()
		g.say(again...) //nolint:contextcheck // the test ends each line itself
		for {
			_, text, err := conn.Read(ctx)
			if err != nil {
				break
			}
			var e bus.Event
			if err := json.Unmarshal(text, &e); err != nil {
				g.t.Error(err)
			}
			g.hear(e)
		}
		_ = conn.CloseNow()
		g.breaks.Add(1)
	}
}

func (g *game) hear(e bus.Event) {
	g.lock.Lock()
	defer g.lock.Unlock()
	switch {
	case e.Topic == "me" && e.Kind != "goals":
		g.said <- e
	case e.Kind == "fact":
		var told party.Told
		_ = json.Unmarshal(e.Data, &told)
		g.from[e.From] = true
		for _, f := range told.Facts {
			g.told[f.Kind+" "+f.Key] = max(g.told[f.Kind+" "+f.Key], f.Value)
		}
	case e.Kind == "ping":
		var p party.Ping
		_ = json.Unmarshal(e.Data, &p)
		g.from[e.From] = true
		g.pings = append(g.pings, p)
	case e.Kind == "end":
		delete(g.goals, e.Topic)
	case e.Kind == "goal" || e.Kind == "asked":
		g.heard.Add(1)
		var v shared.View
		_ = json.Unmarshal(e.Data, &v)
		for account, m := range v.Members {
			if m.Report == nil {
				m.Report = g.goals[e.Topic].Members[account].Report
				v.Members[account] = m
			}
		}
		if v.PCs == nil {
			v.PCs = g.goals[e.Topic].PCs
		}
		g.goals[e.Topic] = v
	}
}

// plays has a line until the test ends, and waits for the first one.
func (g *game) plays() *game {
	g.t.Helper()
	ctx, stop := context.WithCancel(g.t.Context())
	var line sync.WaitGroup
	g.t.Cleanup(func() { stop(); line.Wait() })
	line.Go(func() { g.play(ctx) })
	eventually(g.t, "a line", func() bool {
		g.lock.Lock()
		defer g.lock.Unlock()
		return g.conn != nil
	})
	return g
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

// badNetwork gives each line more bytes than the one before, or an unlucky player needs more lines than a minute allows.
func badNetwork() *http.Client {
	var lines atomic.Int64
	return &http.Client{Transport: &http.Transport{
		DialContext: func(ctx context.Context, network, address string) (net.Conn, error) {
			c, err := (&net.Dialer{}).DialContext(ctx, network, address)
			if err != nil {
				return nil, err
			}
			line := &badLine{Conn: c}
			line.left.Store(lines.Add(1) * (500 + rand.Int64N(2500)))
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
		listeners.Go(func() { g.play(ctx) })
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

// A stranger has a limit before anything asks the database, and so has who is signed in.
func TestLimitBeforeTheDatabase(t *testing.T) {
	url := start(t, 2)
	stranger, anna, ben := &game{t: t, url: url, client: &http.Client{}}, join(t, url, 0, nil), join(t, url, 1, nil)
	passed := func(g *game, path string, want int) (n int) {
		for range 2 * asksAMinute {
			if got, _ := g.ask("GET", path, ""); got == want {
				n++
			}
		}
		return n
	}
	if n := passed(stranger, "/v1/me", http.StatusUnauthorized); n > mineAMinute {
		t.Error("without a token:", n)
	}
	if n := passed(anna, "/v1/me", http.StatusOK); n != mineAMinute {
		t.Error("with one:", n)
	}
	if n := passed(anna, "/healthz", http.StatusNotFound); n != 0 {
		t.Error("the address as a whole:", n)
	}
	if got, _ := ben.ask("GET", "/healthz", ""); got != http.StatusNotFound {
		t.Error("who asks that is for the owner alone:", got)
	}
	if got, _ := ben.ask("GET", "/v1/me", ""); got != http.StatusOK {
		t.Error("another player:", got)
	}
}

// One person with a /48 calls from another home each time.
func TestLimitOfASite(t *testing.T) {
	url, passed := start(t, 1), 0
	for n := range askedBySite + 100 {
		g := &game{t: t, url: url, id: fmt.Sprintf("%04x", n), token: fmt.Sprint("wrong", n), client: http.DefaultClient, site: true}
		if got, _ := g.ask("GET", "/v1/me", ""); got == http.StatusUnauthorized {
			passed++
		}
	}
	if passed != askedBySite {
		t.Error("asked the database", passed, "times")
	}
}

func TestCost(t *testing.T) {
	for name, c := range map[string]struct {
		e    bus.Event
		want int
	}{
		"two facts":      {e: saw(t, party.Fact{}, party.Fact{}), want: 2},
		"a small report": {e: bus.Event{Topic: aGoal, Kind: "report", Data: data(t, "his 7")}, want: heavy},
		"a large report": {e: bus.Event{Topic: aGoal, Kind: "report", Data: data(t, strings.Repeat("x", 90<<10))}, want: heavy + 90},
	} {
		if got := cost(c.e); got != c.want {
			t.Errorf("%s: %d, want %d", name, got, c.want)
		}
	}
}

// The id comes back to the game, and may wait for a slow one.
func TestLongID(t *testing.T) {
	g := join(t, start(t, 1), 0, nil).plays()
	join := func(size int) {
		g.say(bus.Event{V: 1, ID: strings.Repeat("i", size), Topic: "goal/" + goalID(1), Kind: "join"})
	}
	join(mostID)
	if got := <-g.said; len(got.Data) < mostID {
		t.Error(string(got.Data))
	}
	join(mostID + 1)
	eventually(t, "the line ends", func() bool { return g.breaks.Load() > 0 })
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
		"GET /v1/bus", "DELETE /v1/login",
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
	if got, _ := player.ask("GET", "/v1/bus", ""); got != http.StatusUnauthorized {
		t.Error("after signing out:", got)
	}
}

// The limits of the server for a whole answer do not cut a line.
func TestTheLineIsNotCut(t *testing.T) {
	_, short := startBoth(t, 2)
	both := []string{playerID(0), playerID(1)}
	a, b := join(t, short, 0, both).plays(), join(t, short, 1, both).plays()
	time.Sleep(3 * shortLimit)
	b.see(party.Fact{Scope: "dungeon", Kind: "secret", Key: "Altar/1", Value: 1})
	eventually(t, "the fact arrives", func() bool { return len(a.knows()) == 1 })
	if a.breaks.Load()+b.breaks.Load() != 0 {
		t.Error("the line was cut")
	}
}

// What is wrong is answered, and the line goes on. What is no message at all ends it.
func TestNonsense(t *testing.T) {
	url := start(t, 1)
	g := join(t, url, 0, nil).plays()
	message := func(topic, kind, data string) bus.Event {
		return bus.Event{V: 1, ID: "1", Topic: topic, Kind: kind, Data: json.RawMessage(data)}
	}
	for name, c := range map[string]struct {
		e    bus.Event
		want string
	}{
		"21 facts":            {message("party", "fact", `{"facts":[{}`+strings.Repeat(",{}", 20)+`]}`), "refused"},
		"facts that are none": {message("party", "fact", `"all of them"`), "refused"},
		"a place far out":     {message("party", "ping", `{"x":99999999,"y":1,"z":1}`), "refused"},
		"no server":           {message("here", "party", `{"party":[]}`), "refused"},
		"a goal of nobody":    {message("goal/"+goalID(1), "join", `{}`), "refused"},
		"no id of a goal":     {message("goal/1", "set", `{"wanted":{},"invite":[]}`), "refused"},
		"a kind of later":     {message("party", "dance", `{}`), "done"},
		"a topic of later":    {message("weather", "rain", `{}`), "done"},
		"a fact of later":     {message("party", "fact", `{"facts":[{"scope":"moon","kind":"a","key":"b","value":1}]}`), "done"},
	} {
		g.say(c.e)
		if got := <-g.said; got.Kind != c.want {
			t.Errorf("%s: %s %s, want %s", name, got.Kind, got.Data, c.want)
		}
	}
	if g.breaks.Load() != 0 {
		t.Error("the line broke")
	}
	for name, text := range map[string]string{
		"no JSON": `<script>`, "another version": `{"v":2,"topic":"party","kind":"fact"}`,
		"10 MB of text": `{"v":1,"topic":"` + strings.Repeat("a", 10<<20) + `"}`,
	} {
		conn, _, err := g.dial(t.Context())
		if err != nil {
			t.Fatal(err)
		}
		ctx, stop := context.WithTimeout(t.Context(), 10*time.Second)
		_ = conn.Write(ctx, websocket.MessageText, []byte(text))
		for err == nil {
			_, _, err = conn.Read(ctx)
		}
		if errors.Is(err, context.DeadlineExceeded) {
			t.Error(name, "does not end the line")
		}
		stop()
		_ = conn.CloseNow()
	}
}

// A ping is for who is there: each of the party hears it once, a stranger and who comes later do not.
func TestPing(t *testing.T) {
	url := start(t, 4)
	three := []string{playerID(0), playerID(1), playerID(2)}
	a, b := join(t, url, 0, three).plays(), join(t, url, 1, three).plays()
	stranger := join(t, url, 3, append(three, playerID(3))).plays()
	for n, g := range []*game{a, b, stranger} {
		g.see(party.Fact{Scope: "dungeon", Kind: "secret", Key: fmt.Sprint("Altar/", n+1), Value: 1})
	}
	b.see(party.Fact{Scope: "dungeon", Kind: "secret", Key: "Altar/4", Value: 1})
	eventually(t, "the two hear each other", func() bool { return len(a.knows()) >= 2 && len(b.knows()) >= 3 })
	here := party.Ping{X: 1, Y: 70, Z: -5}
	a.say(bus.Event{V: 1, Topic: "party", Kind: "ping", From: playerID(2), Data: data(t, here)})
	b.say(saw(t, party.Fact{Scope: "dungeon", Kind: "secret", Key: "Altar/5", Value: 1}))
	pings := func(g *game) []party.Ping {
		g.lock.Lock()
		defer g.lock.Unlock()
		return slices.Clone(g.pings)
	}
	eventually(t, "b hears the ping", func() bool { return len(pings(b)) > 0 })
	late := join(t, url, 2, three).plays()
	eventually(t, "who comes late has the facts", func() bool { return len(late.knows()) >= 3 })
	here.Server = "m1"
	if got := pings(b); !slices.Equal(got, []party.Ping{here}) {
		t.Error("b heard", got)
	}
	if b.from[playerID(2)] {
		t.Error("a game said that it is somebody else")
	}
	if n := len(pings(a)) + len(pings(stranger)) + len(pings(late)); n != 0 {
		t.Error(n, "pings for who should hear none")
	}
}

// One game reads nothing while 200 others talk to it. It holds up nobody, and when it is back it has all.
func TestAGameThatDoesNotRead(t *testing.T) {
	url := start(t, 3)
	three := []string{playerID(0), playerID(1), playerID(2)}
	a, b := join(t, url, 0, three).plays(), join(t, url, 1, three).plays()
	deaf := join(t, url, 2, three)
	conn, _, err := deaf.dial(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	_ = conn.Write(t.Context(), websocket.MessageText, data(t, deaf.here()))
	var slow time.Duration
	for n := range 200 {
		began := time.Now()
		key := fmt.Sprintf("%s/%d", []string{"Cathedral", "Layers", "Waterfall"}[n/8%3], n%8+1)
		b.see(party.Fact{Scope: "dungeon", Kind: "secret", Key: key, Value: 1})
		a.say(bus.Event{V: 1, Topic: "party", Kind: "ping", Data: data(t, party.Ping{X: n})})
		if n < 24 {
			eventually(t, "the fact arrives", func() bool { return len(a.knows()) == n+1 })
			slow = max(slow, time.Since(began))
		}
	}
	if slow > 2*time.Second {
		t.Error("a fact took", slow)
	}
	_ = conn.CloseNow()
	deaf.plays()
	eventually(t, "the deaf one has all", func() bool { return len(deaf.knows()) == 24 })
}

func TestTheTokenIsTakenBack(t *testing.T) {
	url := start(t, 1)
	g := join(t, url, 0, nil)
	conn, _, err := g.dial(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	if got, _ := g.ask("DELETE", "/v1/login", ""); got != http.StatusNoContent {
		t.Error("signing out:", got)
	}
	ctx, stop := context.WithTimeout(t.Context(), 10*time.Second)
	defer stop()
	_, _, _ = conn.Read(ctx) // its goals
	_, text, err := conn.Read(ctx)
	if err != nil || !strings.Contains(string(text), `"ended"`) {
		t.Errorf("heard %q, %v", text, err)
	}
}

// A game that is gone without a word gives its place back.
func TestADeadLineEnds(t *testing.T) {
	conn, _, err := join(t, start(t, 1), 0, nil).dial(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	time.Sleep(silence + 3*keepalive) // who does not read answers no ping
	ctx, stop := context.WithTimeout(t.Context(), 5*time.Second)
	defer stop()
	for err == nil {
		_, _, err = conn.Read(ctx)
	}
	if errors.Is(err, context.DeadlineExceeded) {
		t.Error("the line is still there")
	}
}
