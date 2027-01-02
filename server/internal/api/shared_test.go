package api

import (
	"context"
	"encoding/json"
	"fmt"
	"github.com/0mega24/geode/server/internal/q"
	"maps"
	"net/http"
	"slices"
	"strings"
	"testing"
	"time"

	"github.com/jackc/pgx/v5"

	"github.com/0mega24/geode/server/internal/bus"
	"github.com/0mega24/geode/server/internal/pg"
	"github.com/0mega24/geode/server/internal/pgtest"
	"github.com/0mega24/geode/server/internal/shared"
)

func goalID(n int) string { return fmt.Sprintf("00000000-0000-4000-9000-%012d", n) }

func players(t *testing.T, n int) []*game {
	t.Helper()
	url := start(t, n)
	var out []*game
	for i := range n {
		out = append(out, join(t, url, i, nil).plays())
	}
	return out
}

// goal does something to goal n and waits for the answer, which has to be want.
func (g *game) goal(want string, n int, kind string, value any) {
	g.t.Helper()
	text, err := json.Marshal(value)
	if err != nil {
		g.t.Fatal(err)
	}
	g.say(bus.Event{V: 1, ID: kind, Topic: "goal/" + goalID(n), Kind: kind, Data: text})
	if got := <-g.said; got.Kind != want {
		g.t.Fatalf("%s goal %d: %s %s, want %s", kind, n, got.Kind, got.Data, want)
	}
}

func wanting(what string, invite ...int) shared.Goal {
	g := shared.Goal{Wanted: what, Invite: []string{}}
	for _, n := range invite {
		g.Invite = append(g.Invite, playerID(n))
	}
	return g
}

// sees waits until the game knows goal 1 so: its own state, what is wanted, and each member with state and report.
// An empty text is no goal at all.
func (g *game) sees(want string) {
	g.t.Helper()
	got := ""
	shows := func() bool {
		g.lock.Lock()
		defer g.lock.Unlock()
		v, is := g.goals["goal/"+goalID(1)]
		got = ""
		if is {
			all := []string{v.State + " " + v.Wanted}
			for _, account := range slices.Sorted(maps.Keys(v.Members)) {
				m := v.Members[account]
				report := ""
				if m.Report != nil {
					report = *m.Report
				}
				all = append(all, account[len(account)-1:]+" "+m.State+" "+report)
			}
			got = strings.Join(all, ", ")
		}
		return got == want
	}
	defer func() {
		if g.t.Failed() {
			g.t.Logf("player %s sees %q, want %q", g.id[len(g.id)-1:], got, want)
		}
	}()
	eventually(g.t, want, shows)
}

// Each hears at once what another one has, and nobody more than they may.
func TestFriendsGather(t *testing.T) {
	p := players(t, 4)
	anna, ben, cleo, stranger := p[0], p[1], p[2], p[3]
	anna.goal("done", 1, "set", wanting("512", 1))
	anna.sees("joined 512, 0 joined ")
	anna.goal("done", 1, "report", "100")
	ben.sees("asked ")
	ben.goal("done", 1, "take", nil)
	ben.sees("invited 512")
	ben.goal("refused", 1, "report", "9")

	ben.goal("done", 1, "join", nil)
	ben.sees("joined 512, 0 joined 100, 1 joined ")
	ben.goal("done", 1, "report", "140")
	anna.sees("joined 512, 0 joined , 1 joined 140")

	anna.goal("done", 1, "set", wanting("600", 2))
	cleo.sees("asked ")
	cleo.goal("done", 1, "join", nil)
	cleo.sees("joined 600, 0 joined 100, 1 joined 140, 2 joined ")

	ben.goal("done", 1, "leave", map[string]bool{})
	ben.sees("left 600")
	ben.goal("refused", 1, "report", "999")
	anna.sees("joined 600, 0 joined , 1 left 140, 2 joined ")
	ben.goal("done", 1, "join", nil)
	ben.sees("joined 600, 0 joined 100, 1 joined 140, 2 joined ")

	ben.goal("done", 1, "leave", map[string]bool{"forget": true})
	ben.sees("")
	anna.sees("joined 600, 0 joined , 2 joined ")
	ben.goal("refused", 1, "join", nil)

	for kind, value := range map[string]any{
		"join": nil, "report": "1", "leave": map[string]bool{"forget": true}, "set": wanting("1"), "end": nil,
	} {
		stranger.goal("refused", 1, kind, value)
	}
	stranger.sees("")
	cleo.goal("refused", 1, "set", wanting("1"))
	cleo.goal("refused", 1, "end", nil)
	anna.goal("refused", 1, "leave", map[string]bool{})
	anna.sees("joined 600, 0 joined , 2 joined ")

	anna.goal("done", 1, "end", nil)
	anna.sees("")
	cleo.sees("")
	cleo.goal("refused", 1, "report", "1")
}

// A game that starts anew gets its own report back too: it may be on another PC.
func TestAGameStartsAnew(t *testing.T) {
	url := start(t, 2)
	anna, ben := join(t, url, 0, nil).plays(), join(t, url, 1, nil).plays()
	anna.goal("done", 1, "set", wanting("512", 1))
	anna.goal("done", 1, "report", "100")
	ben.goal("done", 1, "join", nil)
	ben.goal("done", 1, "report", "140")
	again := &game{t: t, url: url, id: anna.id, token: anna.token, client: anna.client, goals: map[string]shared.View{}}
	again.plays().sees("joined 512, 0 joined 100, 1 joined 140")
}

func TestLimitsOfGoals(t *testing.T) {
	p := players(t, 9)
	anna := p[0]
	// None of these is a player here. Were they kept, the goal would be full.
	anna.goal("done", 1, "set", wanting("1", 91, 92, 93, 94, 95, 96, 97))
	anna.goal("done", 1, "set", wanting("1", 1, 2, 3, 4, 5, 6, 7))
	anna.goal("refused", 1, "set", wanting("1", 8))
	p[7].sees("asked ")
	p[8].sees("")
	for n := 2; n <= 20; n++ {
		anna.goal("done", n, "set", wanting("1"))
	}
	anna.goal("refused", 21, "set", wanting("1"))
	anna.goal("refused", 1, "set", wanting(strings.Repeat("a", 9<<10)))
	anna.goal("refused", 1, "report", strings.Repeat("a", 97<<10))
	anna.goal("done", 1, "report", strings.Repeat("a", 90<<10))
}

// ring says for which PC the game has keys of goal 1, in which round, and who else has some.
func (g *game) ring(want string) {
	g.t.Helper()
	eventually(g.t, want, func() bool {
		g.lock.Lock()
		defer g.lock.Unlock()
		v := g.goals["goal/"+goalID(1)]
		got := []string{fmt.Sprintf("%d %q", v.Round, v.Ring)}
		for _, account := range slices.Sorted(maps.Keys(v.Ringed)) {
			got = append(got, account[len(account)-1:]+strings.Join(v.Ringed[account], ""))
		}
		return strings.Join(got, " ") == want
	})
}

func (g *game) uses(want, pc string) {
	g.t.Helper()
	g.say(bus.Event{V: 1, ID: "pc", Topic: "me", Kind: "pc", Data: json.RawMessage(fmt.Sprintf(`{"pc":%q}`, pc))})
	if got := <-g.said; got.Kind != want {
		g.t.Fatalf("%s: %s %s, want %s", pc, got.Kind, got.Data, want)
	}
}

func keys(round int32, rings ...string) shared.Keys {
	k := shared.Keys{Round: round, Rings: []shared.Ring{}}
	for _, r := range rings {
		n, pc, _ := strings.Cut(r, " ")
		pc, ring, _ := strings.Cut(pc, " ")
		k.Rings = append(k.Rings, shared.Ring{Account: playerID(int(n[0] - '0')), PC: pc, Ring: ring})
	}
	return k
}

func TestKeysOfAGoal(t *testing.T) {
	p := players(t, 4)
	anna, ben, stranger := p[0], p[1], p[3]
	anna.uses("done", "a")
	anna.goal("done", 1, "set", wanting("512", 1))
	ben.goal("done", 1, "take", nil)
	anna.goal("done", 1, "keys", keys(1, "0 a one", "1 b early", "3 s stranger"))
	anna.ring(`1 "one" 0a`)

	// A PC that is new is told to all, and any member locks the keys for it. The first ring stays.
	ben.uses("done", "b")
	anna.pcs("0a 1b")
	ben.goal("refused", 1, "keys", keys(1, "1 b mine"))
	anna.goal("done", 1, "keys", keys(1, "1 b two", "0 a other"))
	ben.ring(`1 "two" 0a 1b`)
	anna.ring(`1 "one" 0a 1b`)

	ben.goal("done", 1, "join", nil)
	ben.goal("done", 1, "leave", map[string]bool{})
	ben.ring(`1 "" 0a 1b`)
	anna.goal("refused", 1, "keys", keys(3, "0 a late"))
	anna.goal("done", 1, "keys", keys(2, "0 a three", "1 b left"))
	anna.ring(`2 "three" 0a`)
	anna.goal("refused", 1, "keys", keys(1, "0 a old"))
	stranger.uses("done", "s")
	stranger.goal("refused", 1, "keys", keys(3, "3 s mine"))
	anna.goal("refused", 1, "keys", keys(3, "0 a "+strings.Repeat("a", 5<<10)))
	anna.ring(`2 "three" 0a`)

	stranger.uses("refused", "")
	for _, pc := range []string{"c", "d", "e", "f"} {
		anna.uses("done", pc)
	}
	anna.pcs("0c0d0e0f 1b")
}

// pcs waits until the game knows these public keys for goal 1.
func (g *game) pcs(want string) {
	g.t.Helper()
	eventually(g.t, want, func() bool {
		g.lock.Lock()
		defer g.lock.Unlock()
		var all []string
		pcs := g.goals["goal/"+goalID(1)].PCs
		for _, account := range slices.Sorted(maps.Keys(pcs)) {
			one := []string{}
			for _, card := range pcs[account] {
				var c struct{ PC string }
				_ = json.Unmarshal(card, &c)
				one = append(one, account[len(account)-1:]+c.PC)
			}
			all = append(all, strings.Join(one, ""))
		}
		return strings.Join(all, " ") == want
	})
}

// quiet waits for what is on its way, and says how often the game was told of a goal since before.
func (g *game) quiet(before int32) int32 {
	g.t.Helper()
	g.goal("refused", 99, "join", nil) // all that was before it has been told by then
	return g.heard.Load() - before
}

// Who asks a player to join learns nothing of them, as long as their game does not know who asks.
func TestWhoAsksHearsNothing(t *testing.T) {
	url := start(t, 2)
	stranger, ben := join(t, url, 0, nil).plays(), join(t, url, 1, nil)
	stranger.goal("done", 1, "set", wanting("512", 1))
	stranger.sees("joined 512, 0 joined ")
	before := stranger.heard.Load()
	ben.plays().uses("done", "b")
	ben.sees("asked ")
	ben.uses("done", "b2")
	if n := stranger.quiet(before); n != 0 {
		t.Errorf("the stranger heard %d times that Ben plays", n)
	}
	stranger.pcs(" ")

	ben.goal("done", 1, "take", nil)
	ben.sees("invited 512")
	stranger.pcs(" 1b1b2")
	ben.goal("done", 1, "join", nil)
	stranger.sees("joined 512, 0 joined , 1 joined ")
	ben.goal("done", 1, "take", nil)
	ben.sees("joined 512, 0 joined , 1 joined ")
	before = stranger.heard.Load()
	ben.uses("done", "b2")
	if n := stranger.quiet(before); n != 0 {
		t.Errorf("%d times the same again", n)
	}
}

func TestPutOut(t *testing.T) {
	p := players(t, 3)
	anna, ben, cleo := p[0], p[1], p[2]
	anna.uses("done", "a")
	ben.uses("done", "b")
	anna.goal("done", 1, "set", wanting("512", 1, 2))
	ben.goal("done", 1, "take", nil)
	ben.goal("done", 1, "join", nil)
	cleo.goal("done", 1, "join", nil)
	ben.goal("done", 1, "report", "7")
	anna.goal("done", 1, "keys", keys(1, "0 a one", "1 b two"))
	anna.sees("joined 512, 0 joined , 1 joined 7, 2 joined ")

	out := shared.Goal{Wanted: "512 without Ben", Invite: []string{}, Out: []string{ben.id}}
	ben.goal("refused", 1, "set", out)
	cleo.goal("refused", 1, "set", out)
	anna.goal("done", 1, "set", out)
	ben.sees("")
	anna.sees("joined 512 without Ben, 0 joined , 2 joined ")
	anna.ring(`1 "one" 0a 1b`)
	ben.goal("refused", 1, "join", nil)
	anna.goal("done", 1, "keys", keys(2, "0 a three", "1 b four"))
	anna.ring(`2 "three" 0a`)
	out.Out = []string{anna.id}
	anna.goal("refused", 1, "set", out)
}

// A card that names two PCs is one for the server and another for the games, unless all read what the server wrote.
func TestCardWithTwoNames(t *testing.T) {
	g := players(t, 1)[0]
	g.goal("done", 1, "set", wanting("w"))
	g.say(bus.Event{V: 1, ID: "pc", Topic: "me", Kind: "pc", Data: json.RawMessage(`{"pc":"A","signs":"s","PC":"B","more":1}`)})
	if got := <-g.said; got.Kind != "done" {
		t.Fatal(got.Kind)
	}
	g.pcs("0B")
	g.lock.Lock()
	defer g.lock.Unlock()
	card := string(g.goals["goal/"+goalID(1)].PCs[g.id][0])
	if strings.Contains(card, `"A"`) || strings.Contains(card, "more") || !strings.Contains(card, `"signs"`) {
		t.Error(card)
	}
}

// With a new chat key each day or two the card of a PC is another one and says the same. The server takes it only once in 30
// days, and the others hear of it with something else or over their next line.
func TestNewSignatureIsNoNews(t *testing.T) {
	p := players(t, 2)
	maker, ben := p[0], p[1]
	day := (24 * time.Hour).Milliseconds()
	card := func(signs, signature, kept string, until int64, news int32) {
		before := maker.heard.Load()
		data := fmt.Sprintf(`{"pc":"b","signs":%q,"signature":%q,"until":%d}`, signs, signature, until)
		ben.say(bus.Event{V: 1, ID: "pc", Topic: "me", Kind: "pc", Data: json.RawMessage(data)})
		if got := <-ben.said; got.Kind != "done" {
			t.Fatal(got.Kind)
		}
		if n := maker.quiet(before); n != news {
			t.Errorf("%s: the maker heard %d times of Ben, not %d", signature, n, news)
		}
		if _, text := ben.ask("GET", "/v1/me", ""); !strings.Contains(text, `"signature":"`+kept+`"`) {
			t.Errorf("%s: %q is not kept in %s", signature, kept, text)
		}
	}
	maker.goal("done", 1, "set", wanting("w", 1))
	maker.quiet(0)
	card("s", "one", "one", 0, 0)
	ben.goal("done", 1, "take", nil)
	maker.quiet(0)
	card("s", "two", "one", 29*day, 0)
	card("s", "three", "three", 30*day, 0)
	card("another", "four", "four", 31*day, 1)
}

// A second PC signs in while the first one deletes all.
func TestSignInDuringADelete(t *testing.T) {
	pool := pgtest.As(t, pgtest.New(t), pg.Players)
	url, _ := startOn(t, pool, 1)
	g := join(t, url, 0, nil)
	s := &shared.Service{Pool: pool, Plays: func(string) bool { return true }}
	var word struct{ Word string }
	_, text := g.ask("POST", "/v1/login", "")
	if err := json.Unmarshal([]byte(text), &word); err != nil {
		t.Fatal(err)
	}
	deleting, status := make(chan bool), make(chan int, 1)
	go func() {
		<-deleting
		got, _ := g.ask("POST", "/v1/login/check", fmt.Sprintf(`{"name":"P0","id":%q,"word":%q,"again":true}`, g.id, word.Word))
		status <- got
	}()
	_, err := s.Forget(t.Context(), g.id, func(ctx context.Context, tx pgx.Tx) error {
		close(deleting)
		time.Sleep(time.Second)
		return q.New(tx).EndToken(ctx, g.id)
	})
	if got := <-status; err != nil || got != http.StatusGone {
		t.Error("the other PC is in again:", got, err)
	}
}

// A maker may name anybody to put out. Only who was in the goal is told.
func TestPutOutOfNobody(t *testing.T) {
	s := &shared.Service{Pool: pgtest.As(t, pgtest.New(t), pg.Players), Plays: func(string) bool { return true }}
	if _, err := s.Put(t.Context(), goalID(1), playerID(0), wanting("w", 1)); err != nil {
		t.Fatal(err)
	}
	told, err := s.Put(t.Context(), goalID(1), playerID(0), shared.Goal{Wanted: "w", Out: []string{playerID(1), playerID(2)}})
	if want := []string{playerID(0), playerID(1)}; err != nil || !slices.Equal(told, want) {
		t.Errorf("told %v, want %v: %v", told, want, err)
	}
}

// So many strangers can ask as they like: who plays still has the newest.
func TestOldestAskedGoes(t *testing.T) {
	pool := pgtest.As(t, pgtest.New(t), pg.Players)
	s := &shared.Service{Pool: pool, Plays: func(string) bool { return true }}
	for n := range 60 {
		if _, err := s.Put(t.Context(), goalID(n), playerID(n/20), wanting("w", 9)); err != nil {
			t.Fatal(err)
		}
		if n == 2 {
			if _, err := s.Take(t.Context(), goalID(n), playerID(9)); err != nil {
				t.Fatal(err)
			}
		}
	}
	ids, err := s.Mine(t.Context(), playerID(9))
	if err != nil || len(ids) != 51 {
		t.Fatal(len(ids), err)
	}
	for n, want := range map[int]bool{2: true, 9: false, 10: true, 59: true} {
		if slices.Contains(ids, goalID(n)) != want {
			t.Errorf("goal %d: %v", n, !want)
		}
	}
}

// Ben sees all that is kept of him, and when he wants it gone no table knows him, while Anna goes on.
func TestOwnData(t *testing.T) {
	pool := pgtest.As(t, pgtest.New(t), pg.Players)
	url, _ := startOn(t, pool, 2)
	anna, ben := join(t, url, 0, nil).plays(), join(t, url, 1, nil).plays()
	anna.uses("done", "a")
	ben.uses("done", "b")
	anna.goal("done", 1, "set", wanting("512", 1))
	ben.goal("done", 1, "take", nil)
	anna.goal("done", 1, "keys", keys(1, "0 a one", "1 b two"))
	ben.goal("done", 1, "join", nil)
	ben.goal("done", 1, "report", "his 7")
	ben.goal("done", 2, "set", wanting("64", 0))
	anna.sees("joined 512, 0 joined , 1 joined his 7")

	status, text := ben.ask("GET", "/v1/me", "")
	if status != http.StatusOK {
		t.Fatal(status, text)
	}
	for _, want := range []string{ben.id, goalID(1), goalID(2), "his 7", `"two"`, `"b"`, "signedInUntil"} {
		if !strings.Contains(text, want) {
			t.Errorf("%s is missing in %s", want, text)
		}
	}
	if strings.Contains(text, anna.id) {
		t.Errorf("it tells of Anna: %s", text)
	}

	if status, text := ben.ask("DELETE", "/v1/me", ""); status != http.StatusNoContent {
		t.Fatal(status, text)
	}
	if got := <-ben.said; got.Kind != "deleted" {
		t.Errorf("his other PC hears %s", got.Kind)
	}
	if status, _ := ben.ask("GET", "/v1/me", ""); status != http.StatusUnauthorized {
		t.Errorf("his token is still good: %d", status)
	}
	anna.sees("joined 512, 0 joined ")
	eventually(t, "Anna sees that there are to be new keys", func() bool {
		anna.lock.Lock()
		defer anna.lock.Unlock()
		ringed := anna.goals["goal/"+goalID(1)].Ringed
		return len(ringed) == 2 && len(ringed["00000000-0000-0000-0000-000000000000"]) == 1
	})
	rows, err := pool.Query(t.Context(), `SELECT c.oid::regclass::text FROM pg_class c
		WHERE c.relkind = 'r' AND c.relnamespace = 'public'::regnamespace AND has_table_privilege(c.oid, 'SELECT')`)
	if err != nil {
		t.Fatal(err)
	}
	tables, err := pgx.CollectRows(rows, pgx.RowTo[string])
	if err != nil || len(tables) < 6 {
		t.Fatal(tables, err)
	}
	for _, table := range tables {
		var n int
		err := pool.QueryRow(t.Context(), "SELECT count(*) FROM "+table+" t WHERE t::text LIKE '%' || $1 || '%'", ben.id).Scan(&n)
		if err != nil || n != 0 {
			t.Errorf("%s still has him %d times: %v", table, n, err)
		}
	}
}
