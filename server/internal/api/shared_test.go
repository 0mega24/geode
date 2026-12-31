package api

import (
	"encoding/json"
	"fmt"
	"maps"
	"net/http"
	"slices"
	"strings"
	"testing"
	"time"

	"github.com/0mega24/geode/server/internal/shared"
)

const titanium = "ENCHANTED_TITANIUM"

func goalID(n int) string { return fmt.Sprintf("00000000-0000-4000-9000-%012d", n) }

func chestID(n int) string { return fmt.Sprintf("%032d", n) }

func body(t *testing.T, value any) string {
	t.Helper()
	text, err := json.Marshal(value)
	if err != nil {
		t.Fatal(err)
	}
	return string(text)
}

func wanting(t *testing.T, counts string, items shared.Counts, invite ...int) string {
	t.Helper()
	ids := []string{}
	for _, n := range invite {
		ids = append(ids, playerID(n))
	}
	return body(t, shared.Goal{Schema: 1, Counts: counts, Items: items, Invite: ids})
}

// shared asks for goal 1, and fails the test when the answer has another status.
func (g *game) shared(want int, method, path, body string) shared.View {
	g.t.Helper()
	status, text := g.ask(method, "/v1/shared/"+goalID(1)+path, body)
	if status != want {
		g.t.Fatalf("%s %s: %d %s, want %d", method, path, status, text, want)
	}
	var v shared.View
	if status == http.StatusOK {
		if err := json.Unmarshal([]byte(text), &v); err != nil {
			g.t.Fatal(err, text)
		}
	}
	return v
}

func (g *game) report(at int64, own int64, chests map[string]shared.Chest) shared.View {
	g.t.Helper()
	if chests == nil {
		chests = map[string]shared.Chest{}
	}
	return g.shared(http.StatusOK, "POST", "/me", body(g.t, shared.Report{
		Schema: 1, At: at, Totals: shared.Counts{titanium: own}, Chests: chests,
	}))
}

func (g *game) goals() []shared.View {
	g.t.Helper()
	var list struct{ Goals []shared.View }
	_, text := g.ask("GET", "/v1/shared", "")
	if err := json.Unmarshal([]byte(text), &list); err != nil {
		g.t.Fatal(err, text)
	}
	return list.Goals
}

func holds(t *testing.T, when string, v shared.View, have, mine int64) {
	t.Helper()
	if v.Have[titanium] != have || v.Mine[titanium] != mine {
		t.Errorf("%s: %d, mine %d; want %d, mine %d", when, v.Have[titanium], v.Mine[titanium], have, mine)
	}
}

func chestOf(read, n int64) shared.Chest {
	return shared.Chest{Read: read, Items: shared.Counts{titanium: n}}
}

func players(t *testing.T, n int) []*game {
	t.Helper()
	url := startWithLimit(t, n, 10*time.Second)
	var out []*game
	for i := range n {
		out = append(out, join(t, url, i, nil))
	}
	return out
}

func TestFriendsGather(t *testing.T) {
	p := players(t, 3)
	anna, ben, cleo := p[0], p[1], p[2]
	want := shared.Counts{titanium: 512}
	anna.shared(200, "PUT", "", wanting(t, "gained", want, 1))
	holds(t, "Anna alone", anna.report(0, 100, nil), 100, 100)

	if v := ben.goals()[0]; v.State != "invited" || !maps.Equal(v.Items, want) || len(v.Have)+len(v.Mine)+len(v.Members) != 0 {
		t.Errorf("Ben is only invited and sees %+v", v)
	}
	ben.shared(404, "POST", "/me", body(t, shared.Report{Schema: 1, Totals: shared.Counts{}, Chests: map[string]shared.Chest{}}))
	holds(t, "Ben joined", ben.shared(200, "PUT", "/me", ""), 100, 0)
	holds(t, "Ben gained", ben.report(0, 140, nil), 240, 140)
	holds(t, "the same report twice", ben.report(0, 140, nil), 240, 140)
	holds(t, "an old report comes late", ben.report(0, 20, nil), 240, 140)

	anna.shared(200, "PUT", "", wanting(t, "gained", want, 2))
	holds(t, "Cleo joins late", cleo.shared(200, "PUT", "/me", ""), 240, 0)
	holds(t, "Cleo gained", cleo.report(0, 5, nil), 245, 5)

	ben.shared(204, "DELETE", "/me", "")
	holds(t, "Ben left, what he gained stays", anna.goals()[0], 245, 100)
	if v := ben.goals()[0]; v.State != "left" || len(v.Have)+len(v.Members) != 0 {
		t.Errorf("Ben left and sees %+v", v)
	}
	ben.shared(404, "POST", "/me", body(t, shared.Report{Schema: 1, Totals: shared.Counts{titanium: 999}, Chests: map[string]shared.Chest{}}))
	holds(t, "Ben is back", ben.shared(200, "PUT", "/me", ""), 245, 140)
	holds(t, "Ben goes on", ben.report(0, 150, nil), 255, 150)

	ben.shared(204, "DELETE", "/me?forget=true", "")
	holds(t, "Ben is forgotten", anna.goals()[0], 105, 100)
	if got := ben.goals(); len(got) != 0 {
		t.Errorf("Ben still sees %+v", got)
	}
	ben.shared(404, "PUT", "/me", "")
}

func TestCoopOwns(t *testing.T) {
	p := players(t, 3)
	anna, ben, friend := p[0], p[1], p[2]
	both, other := chestID(1), chestID(2)
	anna.shared(200, "PUT", "", wanting(t, "owned", shared.Counts{titanium: 512}, 1, 2))
	ben.shared(200, "PUT", "/me", "")
	friend.shared(200, "PUT", "/me", "")

	holds(t, "Anna", anna.report(10, 100, map[string]shared.Chest{both: chestOf(10, 64)}), 164, 164)
	holds(t, "one chest, seen by both", ben.report(11, 1, map[string]shared.Chest{both: chestOf(11, 64)}), 165, 65)
	holds(t, "a chest on another island", friend.report(12, 0, map[string]shared.Chest{other: chestOf(12, 30)}), 195, 30)
	holds(t, "Ben takes all out", ben.report(20, 65, map[string]shared.Chest{both: chestOf(20, 0)}), 195, 65)
	holds(t, "Anna has only the old look at it", anna.report(21, 100, map[string]shared.Chest{both: chestOf(10, 64)}), 195, 100)
	holds(t, "Anna gives 60 away", anna.report(30, 40, map[string]shared.Chest{both: chestOf(10, 64)}), 135, 40)
	holds(t, "and Ben has them", ben.report(31, 125, map[string]shared.Chest{both: chestOf(20, 0)}), 195, 125)
	holds(t, "an old report comes late", ben.report(11, 1, map[string]shared.Chest{both: chestOf(11, 64)}), 195, 125)
	holds(t, "a clock years ahead", ben.report(1<<50, 125, map[string]shared.Chest{both: chestOf(1<<50, 0)}), 195, 125)
	holds(t, "and right again", ben.report(time.Now().UnixMilli(), 120, map[string]shared.Chest{both: chestOf(20, 0)}), 190, 120)
	ben.shared(204, "DELETE", "/me", "")
	holds(t, "Ben left with his things", anna.goals()[0], 134, 104)
}

func TestStrangerOfAGoal(t *testing.T) {
	p := players(t, 3)
	anna, ben, stranger := p[0], p[1], p[2]
	want := wanting(t, "gained", shared.Counts{titanium: 512}, 1)
	anna.shared(200, "PUT", "", want)
	anna.report(0, 100, nil)
	report := body(t, shared.Report{Schema: 1, Totals: shared.Counts{titanium: 9}, Chests: map[string]shared.Chest{}})

	if got := stranger.goals(); len(got) != 0 {
		t.Errorf("a stranger sees %+v", got)
	}
	for _, c := range [][3]string{
		{"PUT", "/me", ""}, {"POST", "/me", report}, {"DELETE", "/me", ""}, {"DELETE", "/me?forget=true", ""},
		{"PUT", "", want}, {"DELETE", "", ""},
	} {
		stranger.shared(404, c[0], c[1], c[2])
	}
	ben.shared(200, "PUT", "/me", "")
	ben.shared(404, "PUT", "", want)
	ben.shared(404, "DELETE", "", "")
	holds(t, "nothing changed", anna.goals()[0], 100, 100)
	if got := anna.goals()[0].Members; !slices.Equal(got, []string{playerID(0), playerID(1)}) {
		t.Errorf("members %v", got)
	}
}

func TestMakerChangesAndEnds(t *testing.T) {
	p := players(t, 2)
	anna, ben := p[0], p[1]
	anna.shared(200, "PUT", "", wanting(t, "gained", shared.Counts{titanium: 512}, 1))
	ben.shared(200, "PUT", "/me", "")
	ben.report(0, 140, nil)
	v := anna.shared(200, "PUT", "", wanting(t, "gained", shared.Counts{titanium: 600, "LEATHER": 5}))
	holds(t, "another amount, the same total", v, 140, 0)
	if !maps.Equal(v.Items, shared.Counts{titanium: 600, "LEATHER": 5}) {
		t.Errorf("items %v", v.Items)
	}
	anna.shared(404, "PUT", "", wanting(t, "owned", shared.Counts{titanium: 600}))
	anna.shared(422, "DELETE", "/me", "")
	anna.shared(204, "DELETE", "", "")
	if got := len(anna.goals()) + len(ben.goals()); got != 0 {
		t.Errorf("%d still see it", got)
	}
	ben.shared(404, "POST", "/me", body(t, shared.Report{Schema: 1, Totals: shared.Counts{}, Chests: map[string]shared.Chest{}}))
}

func TestLimitsOfGoals(t *testing.T) {
	p := players(t, 9)
	anna := p[0]
	want := shared.Counts{titanium: 512}
	// None of these is a player here. Were they kept, the goal would be full.
	anna.shared(200, "PUT", "", wanting(t, "gained", want, 91, 92, 93, 94, 95, 96, 97))
	anna.shared(200, "PUT", "", wanting(t, "gained", want, 1, 2, 3, 4, 5, 6, 7))
	anna.shared(409, "PUT", "", wanting(t, "gained", want, 8))
	if got := p[8].goals(); len(got) != 0 {
		t.Errorf("the ninth sees %+v", got)
	}
	for n := 2; n <= 21; n++ {
		status, text := anna.ask("PUT", "/v1/shared/"+goalID(n), wanting(t, "gained", want))
		if status == 200 != (n <= 20) {
			t.Errorf("goal %d: %d %s", n, status, text)
		}
	}
	status, _ := anna.ask("PUT", "/v1/shared/"+goalID(1), `{"schema":1,"counts":"`+strings.Repeat("a", 2<<20)+`"}`)
	if status != http.StatusRequestEntityTooLarge && status != 0 {
		t.Errorf("2 MB: %d", status)
	}
	for range sharedPerMinute + 1 {
		status, _ = anna.ask("GET", "/v1/shared", "")
	}
	if status != http.StatusTooManyRequests {
		t.Errorf("asked %d times: %d", sharedPerMinute, status)
	}
	if len(p[1].goals()) != 1 {
		t.Error("another player has to wait too")
	}
}
