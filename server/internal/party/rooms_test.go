package party

import (
	"context"
	"errors"
	"fmt"
	"maps"
	"math/rand/v2"
	"slices"
	"sync"
	"testing"
	"testing/synctest"
	"time"

	"github.com/0mega24/geode/server/internal/bus"
)

func playerID(n int) string { return fmt.Sprintf("00000000-0000-4000-8000-%012d", n) }

func ids(n int) []string {
	var out []string
	for i := range n {
		out = append(out, playerID(i))
	}
	return out
}

func taken(room string, n int) Fact { return Fact{"dungeon", "secret", fmt.Sprint(room, "/", n), 1} }

// rooms with the bus above them, as in the server.
type rooms struct {
	*Rooms
	lines *bus.Bus
}

func start() rooms {
	lines := bus.New()
	return rooms{New(lines.Wake), lines}
}

// say is where somebody is and then what they saw there.
func (r rooms) say(t *testing.T, id, server string, party []string, facts ...Fact) {
	t.Helper()
	must(t, r.Enter(id, Here{server, party}))
	if len(facts) > 0 {
		must(t, r.See(id, Seen{facts}))
	}
}

// heard is the memory of one game: what it was told, merged as the mod does.
type heard struct {
	lock sync.Mutex
	best map[Fact]int
	from map[string]bool
}

func (h *heard) take(told Told) {
	h.lock.Lock()
	defer h.lock.Unlock()
	h.from[told.From] = true
	for _, f := range told.Facts {
		value := f.Value
		f.Value = 0
		h.best[f] = max(h.best[f], value)
	}
}

func (h *heard) all() map[Fact]int {
	h.lock.Lock()
	defer h.lock.Unlock()
	return maps.Clone(h.best)
}

// listen runs until the test ends or stop is called.
func listen(t *testing.T, r rooms, id string) (*heard, func()) {
	t.Helper()
	h := &heard{best: map[Fact]int{}, from: map[string]bool{}}
	ctx, stop := context.WithCancel(t.Context())
	ctx, l, err := r.lines.Open(ctx, id)
	must(t, err)
	go func() {
		defer r.lines.Close(id, l)
		for hearing := (Hearing{ID: id}); ; {
			for _, told := range r.News(&hearing) {
				h.take(told)
			}
			select {
			case <-ctx.Done():
				return
			case <-l.Wake:
			case <-time.After(20 * time.Second):
			}
		}
	}()
	return h, stop
}

func must(t *testing.T, err error) {
	t.Helper()
	if err != nil {
		t.Fatal(err)
	}
}

// Five see things in any order, say some twice, lose some on the way and say them again, and lose their network.
func TestAllFiveAgreeInAnyOrder(t *testing.T) {
	for seed := range uint64(1000) {
		synctest.Test(t, func(t *testing.T) {
			dice := rand.New(rand.NewPCG(seed, 1))
			r, five := start(), ids(5)
			want := map[Fact]int{}
			var words []func()
			games := map[string]*heard{}
			stops := map[string]func(){}
			for _, id := range five {
				games[id], stops[id] = listen(t, r, id)
				r.say(t, id, "m1", five)
				for range 6 {
					f := taken("Altar", 1+dice.IntN(6))
					if dice.IntN(3) == 0 {
						f = Fact{"dungeon", "found", "Deathmite", 1 + dice.IntN(6)}
					}
					key := f
					key.Value = 0
					want[key] = max(want[key], f.Value)
					for range 1 + dice.IntN(2) {
						words = append(words, func() {
							r.say(t, id, "m1", five, f)
							games[id].take(Told{id, "m1", []Fact{f}})
						})
					}
				}
			}
			dice.Shuffle(len(words), func(i, j int) { words[i], words[j] = words[j], words[i] })
			for i, word := range words {
				word()
				if i%7 == 0 {
					id := five[dice.IntN(5)]
					stops[id]()
					games[id], stops[id] = listen(t, r, id)
				}
			}
			synctest.Wait()
			for _, id := range five {
				if got := games[id].all(); !maps.Equal(got, want) {
					t.Fatalf("seed %d, %s has %v, want %v", seed, id, got, want)
				}
			}
		})
	}
}

// Each case is a pair who say things on the same server of Hypixel. The first listens.
func TestWhoHearsWhom(t *testing.T) {
	a, b := playerID(1), playerID(2)
	for name, c := range map[string]struct {
		mine, theirs []string
		server       string // of the second
		want         bool
	}{
		"each names the other":           {[]string{a, b}, []string{a, b}, "m1", true},
		"a stranger names me":            {[]string{a}, []string{a, b}, "m1", false},
		"I name somebody who does not":   {[]string{a, b}, []string{b}, "m1", false},
		"the same party, another server": {[]string{a, b}, []string{a, b}, "m2", false},
	} {
		t.Run(name, func(t *testing.T) {
			synctest.Test(t, func(t *testing.T) {
				r := start()
				r.say(t, a, "m1", c.mine)
				r.say(t, b, c.server, c.theirs, taken("Altar", 1))
				h, _ := listen(t, r, a)
				synctest.Wait()
				r.say(t, b, c.server, c.theirs, taken("Altar", 2))
				synctest.Wait()
				if got := h.from[b]; got != c.want {
					t.Errorf("hears them: %v, want %v", got, c.want)
				}
			})
		})
	}
}

func TestLateRestartedAndThrownOut(t *testing.T) {
	synctest.Test(t, func(t *testing.T) {
		r, five := start(), ids(5)
		for i, id := range five[:4] {
			r.say(t, id, "m1", five, taken("Altar", i+1))
		}
		time.Sleep(6 * time.Minute)
		r.say(t, five[4], "m1", five)
		late, _ := listen(t, r, five[4])
		restarted, _ := listen(t, r, five[2])
		synctest.Wait()
		for name, h := range map[string]*heard{"late": late, "restarted": restarted} {
			if got := len(h.all()); got != 4 {
				t.Errorf("%s has %d facts, want 4", name, got)
			}
		}
		for _, id := range five[:4] {
			r.say(t, id, "m1", five[:4])
		}
		r.say(t, five[0], "m1", five[:4], taken("Altar", 5))
		synctest.Wait()
		if len(late.all()) != 4 || len(restarted.all()) != 5 {
			t.Error("after the fifth was thrown out:", len(late.all()), len(restarted.all()))
		}
	})
}

func TestForgotten(t *testing.T) {
	a, b := playerID(1), playerID(2)
	both := []string{a, b}
	for name, c := range map[string]struct {
		between func(*testing.T, rooms)
		want    int
	}{
		"soon after":    {func(*testing.T, rooms) { time.Sleep(50 * time.Minute) }, 1},
		"an hour later": {func(*testing.T, rooms) { time.Sleep(61 * time.Minute) }, 0},
		"the finder left": {func(t *testing.T, r rooms) {
			t.Helper()
			r.say(t, b, "m2", both)
		}, 1},
		"all left and came back": {func(t *testing.T, r rooms) {
			t.Helper()
			r.say(t, b, "m2", both)
			r.say(t, a, "m2", both)
		}, 0},
	} {
		t.Run(name, func(t *testing.T) {
			synctest.Test(t, func(t *testing.T) {
				r := start()
				r.say(t, a, "m1", both)
				r.say(t, b, "m1", both, taken("Altar", 1))
				c.between(t, r)
				r.say(t, a, "m1", both)
				h, _ := listen(t, r, a)
				synctest.Wait()
				if got := len(h.all()); got != c.want {
					t.Errorf("%d facts, want %d", got, c.want)
				}
			})
		})
	}
}

// The table and the limit of a run hold whatever is said, and nobody is told of it.
func TestOnlyWhatTheTableKnows(t *testing.T) {
	r, a := start(), playerID(1)
	if err := r.See(a, Seen{[]Fact{taken("Altar", 1)}}); !errors.Is(err, ErrNowhere) {
		t.Error("before the game says where it is:", err)
	}
	r.say(t, a, "m1", ids(3), taken("My House", 1), taken("Altar", 99), taken("Altar", 2), taken("Altar", 2))
	got := r.News(&Hearing{ID: a})
	if len(got) != 1 || !slices.Equal(got[0].Facts, []Fact{taken("Altar", 2)}) {
		t.Error("only the one of the table:", got)
	}
}
