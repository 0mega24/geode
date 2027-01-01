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

func said(server string, party []string, facts ...Fact) Say {
	return Say{Schema: version, Server: server, Party: party, Facts: append([]Fact{}, facts...)}
}

// heard is the memory of one game: what it was told, merged as the mod does.
type heard struct {
	lock sync.Mutex
	best map[Fact]int
	from map[string]bool
}

func (h *heard) take(told Told) error {
	h.lock.Lock()
	defer h.lock.Unlock()
	h.from[told.From] = true
	for _, f := range told.Facts {
		value := f.Value
		f.Value = 0
		h.best[f] = max(h.best[f], value)
	}
	return nil
}

func (h *heard) all() map[Fact]int {
	h.lock.Lock()
	defer h.lock.Unlock()
	return maps.Clone(h.best)
}

// listen runs until the test ends or stop is called.
func listen(t *testing.T, r *Rooms, id string) (*heard, func()) {
	t.Helper()
	h := &heard{best: map[Fact]int{}, from: map[string]bool{}}
	ctx, stop := context.WithCancel(t.Context())
	go func() { _ = r.Listen(ctx, id, h.take, func() error { return nil }) }()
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
			r, five := New(), ids(5)
			want := map[Fact]int{}
			var words []func()
			games := map[string]*heard{}
			stops := map[string]func(){}
			for _, id := range five {
				games[id], stops[id] = listen(t, r, id)
				must(t, r.Say(id, said("m1", five)))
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
							must(t, r.Say(id, said("m1", five, f)))
							_ = games[id].take(Told{"m1", id, []Fact{f}})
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
				r := New()
				must(t, r.Say(a, said("m1", c.mine)))
				must(t, r.Say(b, said(c.server, c.theirs, taken("Altar", 1))))
				h, _ := listen(t, r, a)
				synctest.Wait()
				must(t, r.Say(b, said(c.server, c.theirs, taken("Altar", 2))))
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
		r, five := New(), ids(5)
		for i, id := range five[:4] {
			must(t, r.Say(id, said("m1", five, taken("Altar", i+1))))
		}
		time.Sleep(6 * time.Minute)
		must(t, r.Say(five[4], said("m1", five)))
		late, _ := listen(t, r, five[4])
		restarted, _ := listen(t, r, five[2])
		synctest.Wait()
		for name, h := range map[string]*heard{"late": late, "restarted": restarted} {
			if got := len(h.all()); got != 4 {
				t.Errorf("%s has %d facts, want 4", name, got)
			}
		}
		for _, id := range five[:4] {
			must(t, r.Say(id, said("m1", five[:4])))
		}
		must(t, r.Say(five[0], said("m1", five[:4], taken("Altar", 5))))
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
		between func(*testing.T, *Rooms)
		want    int
	}{
		"soon after":    {func(*testing.T, *Rooms) { time.Sleep(50 * time.Minute) }, 1},
		"an hour later": {func(*testing.T, *Rooms) { time.Sleep(61 * time.Minute) }, 0},
		"the finder left": {func(t *testing.T, r *Rooms) {
			t.Helper()
			must(t, r.Say(b, said("m2", both)))
		}, 1},
		"all left and came back": {func(t *testing.T, r *Rooms) {
			t.Helper()
			must(t, r.Say(b, said("m2", both)))
			must(t, r.Say(a, said("m2", both)))
		}, 0},
	} {
		t.Run(name, func(t *testing.T) {
			synctest.Test(t, func(t *testing.T) {
				r := New()
				must(t, r.Say(a, said("m1", both)))
				must(t, r.Say(b, said("m1", both, taken("Altar", 1))))
				c.between(t, r)
				must(t, r.Say(a, said("m1", both)))
				h, _ := listen(t, r, a)
				synctest.Wait()
				if got := len(h.all()); got != c.want {
					t.Errorf("%d facts, want %d", got, c.want)
				}
			})
		})
	}
}

func TestLimits(t *testing.T) {
	synctest.Test(t, func(t *testing.T) {
		r, a, b := New(), playerID(1), playerID(2)
		both := []string{a, b}
		must(t, r.Say(a, said("m1", both)))
		h, _ := listen(t, r, a)
		many := slices.Repeat([]Fact{taken("Altar", 1)}, mostFacts)
		passed := 0
		for range 50 {
			if err := r.Say(b, said("m1", both, many...)); err == nil {
				passed += mostFacts
			} else if !errors.Is(err, ErrFast) {
				t.Fatal(err)
			}
			time.Sleep(20 * time.Millisecond)
		}
		if passed > 60 {
			t.Error(passed, "facts passed in a second")
		}
		time.Sleep(2 * time.Second)
		must(t, r.Say(b, said("m1", both, taken("My House", 1), taken("Altar", 99), taken("Altar", 2))))
		synctest.Wait()
		if got := h.all(); len(got) != 2 {
			t.Error("only the two of the table:", got)
		}
	})
}

func TestTheNewestListenerCounts(t *testing.T) {
	synctest.Test(t, func(t *testing.T) {
		r, a := New(), playerID(1)
		ended := make(chan error, 1)
		go func() { ended <- r.Listen(t.Context(), a, nil, nil) }()
		synctest.Wait()
		_, stop := listen(t, r, a)
		if err := <-ended; !errors.Is(err, ErrReplaced) {
			t.Error(err)
		}
		stop()
		synctest.Wait()
		if r.players[a].wake != nil {
			t.Error("still listens")
		}
	})
}

// A flood of listeners takes no memory without end. Who listens anew is no one more, and a place that gets free is free.
func TestSoManyListenAndNoMore(t *testing.T) {
	synctest.Test(t, func(t *testing.T) {
		r := New()
		nothing := func() error { return nil }
		listens := func(id string) error {
			ctx, stop := context.WithTimeout(t.Context(), time.Second)
			defer stop()
			return r.Listen(ctx, id, nil, nothing)
		}
		_, leave := listen(t, r, playerID(0))
		for n := 1; n < mostLines; n++ {
			listen(t, r, playerID(n))
		}
		synctest.Wait()
		if err := listens(playerID(mostLines)); !errors.Is(err, ErrFull) {
			t.Error("one too many:", err)
		}
		if err := listens(playerID(1)); !errors.Is(err, context.DeadlineExceeded) {
			t.Error("one of them again:", err)
		}
		leave()
		synctest.Wait()
		if err := listens(playerID(mostLines)); !errors.Is(err, context.DeadlineExceeded) {
			t.Error("after one left:", err)
		}
	})
}
