package api

import (
	"encoding/json"
	"fmt"
	"maps"
	"slices"
	"strings"
	"testing"

	"github.com/0mega24/geode/server/internal/bus"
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
	g := shared.Goal{Wanted: json.RawMessage(fmt.Sprintf("%q", what)), Invite: []string{}}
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
			all := []string{v.State + " " + string(v.Wanted)}
			for _, account := range slices.Sorted(maps.Keys(v.Members)) {
				m := v.Members[account]
				all = append(all, account[len(account)-1:]+" "+m.State+" "+string(m.Report))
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
	anna.goal("done", 1, "report", 100)
	anna.sees(`joined "512", 0 joined `)
	ben.sees(`invited "512"`)
	ben.goal("refused", 1, "report", 9)

	ben.goal("done", 1, "join", nil)
	ben.goal("done", 1, "report", 140)
	ben.sees(`joined "512", 0 joined 100, 1 joined `)
	anna.sees(`joined "512", 0 joined , 1 joined 140`)

	anna.goal("done", 1, "set", wanting("600", 2))
	cleo.sees(`invited "600"`)
	cleo.goal("done", 1, "join", nil)
	cleo.sees(`joined "600", 0 joined 100, 1 joined 140, 2 joined `)

	ben.goal("done", 1, "leave", map[string]bool{})
	ben.sees(`left "600"`)
	ben.goal("refused", 1, "report", 999)
	anna.sees(`joined "600", 0 joined , 1 left 140, 2 joined `)
	ben.goal("done", 1, "join", nil)
	ben.sees(`joined "600", 0 joined 100, 1 joined 140, 2 joined `)

	ben.goal("done", 1, "leave", map[string]bool{"forget": true})
	ben.sees("")
	anna.sees(`joined "600", 0 joined , 2 joined `)
	ben.goal("refused", 1, "join", nil)

	for kind, value := range map[string]any{
		"join": nil, "report": 1, "leave": map[string]bool{"forget": true}, "set": wanting("1"), "end": nil,
	} {
		stranger.goal("refused", 1, kind, value)
	}
	stranger.sees("")
	cleo.goal("refused", 1, "set", wanting("1"))
	cleo.goal("refused", 1, "end", nil)
	anna.goal("refused", 1, "leave", map[string]bool{})
	anna.sees(`joined "600", 0 joined , 2 joined `)

	anna.goal("done", 1, "end", nil)
	anna.sees("")
	cleo.sees("")
	cleo.goal("refused", 1, "report", 1)
}

// A game that starts anew gets its own report back too: it may be on another PC.
func TestAGameStartsAnew(t *testing.T) {
	url := start(t, 2)
	anna, ben := join(t, url, 0, nil).plays(), join(t, url, 1, nil).plays()
	anna.goal("done", 1, "set", wanting("512", 1))
	anna.goal("done", 1, "report", 100)
	ben.goal("done", 1, "join", nil)
	ben.goal("done", 1, "report", 140)
	again := &game{t: t, url: url, id: anna.id, token: anna.token, client: anna.client, goals: map[string]shared.View{}}
	again.plays().sees(`joined "512", 0 joined 100, 1 joined 140`)
}

func TestLimitsOfGoals(t *testing.T) {
	p := players(t, 9)
	anna := p[0]
	// None of these is a player here. Were they kept, the goal would be full.
	anna.goal("done", 1, "set", wanting("1", 91, 92, 93, 94, 95, 96, 97))
	anna.goal("done", 1, "set", wanting("1", 1, 2, 3, 4, 5, 6, 7))
	anna.goal("refused", 1, "set", wanting("1", 8))
	p[7].sees(`invited "1"`)
	p[8].sees("")
	for n := 2; n <= 20; n++ {
		anna.goal("done", n, "set", wanting("1"))
	}
	anna.goal("refused", 21, "set", wanting("1"))
	anna.goal("refused", 1, "set", wanting(strings.Repeat("a", 9<<10)))
	anna.goal("refused", 1, "report", strings.Repeat("a", 97<<10))
	anna.goal("done", 1, "report", strings.Repeat("a", 90<<10))
}
