package bus

import (
	"context"
	"errors"
	"fmt"
	"slices"
	"strconv"
	"testing"
	"testing/synctest"
	"time"
)

func playerID(n int) string { return fmt.Sprintf("00000000-0000-4000-8000-%012d", n) }

// A flood of lines takes no memory without end. A new line of the same player is no one more, and a free place is free.
func TestSoManyLinesAndNoMore(t *testing.T) {
	b := New()
	open := func(n int) (context.Context, *Line, error) { return b.Open(t.Context(), playerID(n)) }
	first, one, err := open(0)
	for n := 1; n < mostLines && err == nil; n++ {
		_, _, err = open(n)
	}
	if err != nil {
		t.Fatal(err)
	}
	if _, _, err := open(mostLines); !errors.Is(err, ErrFull) {
		t.Error("one too many:", err)
	}
	_, again, err := open(0)
	if err != nil {
		t.Error("one of them again:", err)
	}
	if !errors.Is(context.Cause(first), ErrReplaced) {
		t.Error("the line before goes on:", context.Cause(first))
	}
	b.Close(playerID(0), one)
	if _, _, err := open(mostLines); !errors.Is(err, ErrFull) {
		t.Error("the end of a replaced line gave a place back:", err)
	}
	b.Close(playerID(0), again)
	if _, _, err := open(mostLines); err != nil {
		t.Error("after one left:", err)
	}
}

// Who talks too much waits for it, and comes no faster through with a new line.
func TestTheBudget(t *testing.T) {
	synctest.Test(t, func(t *testing.T) {
		b := New()
		said := 0
		for start := time.Now(); time.Since(start) < 10*time.Second; said += 20 {
			_, l, err := b.Open(t.Context(), playerID(1))
			if err != nil {
				t.Fatal(err)
			}
			time.Sleep(b.Spend(playerID(1), 20))
			b.Close(playerID(1), l)
		}
		if said < 220 || said > 260 {
			t.Error(said, "facts passed in 10 seconds")
		}
		if wait := b.Spend(playerID(2), 20); wait != 0 {
			t.Error("another player waits", wait)
		}
	})
}

// A game that reads nothing keeps the last moments and each topic once, however much happens.
func TestALineThatIsNotRead(t *testing.T) {
	b := New()
	_, l, err := b.Open(t.Context(), playerID(1))
	if err != nil {
		t.Fatal(err)
	}
	for n := range 1000 {
		b.Tell(playerID(1), Event{ID: strconv.Itoa(n)})
		b.Changed(playerID(1), fmt.Sprint("goal/", n%3))
	}
	changed, moments := b.Take(l)
	if !slices.Equal(changed, []string{"goal/0", "goal/1", "goal/2"}) {
		t.Error(changed)
	}
	if len(moments) != mostMoments || moments[0].ID != "968" || moments[mostMoments-1].ID != "999" {
		t.Error(len(moments), "moments, from", moments[0].ID)
	}
	if changed, moments := b.Take(l); len(changed)+len(moments) != 0 {
		t.Error("told twice:", changed, moments)
	}
}

// While all of a player is deleted nothing of theirs goes on, and nothing new begins.
func TestHoldWaitsForTheLastWord(t *testing.T) {
	synctest.Test(t, func(t *testing.T) {
		b, me := New(), playerID(1)
		_, old, _ := b.Open(t.Context(), me)
		ctx, line, _ := b.Open(t.Context(), me)
		held := make(chan func())
		go func() {
			release, err := b.Hold(t.Context(), me, Event{Kind: "last"})
			if err != nil {
				t.Error(err)
			}
			held <- release
		}()
		<-ctx.Done()
		if _, _, err := b.Open(t.Context(), me); !errors.Is(err, ErrHeld) {
			t.Error("a new line:", err)
		}
		b.Close(me, line)
		synctest.Wait()
		select {
		case <-held:
			t.Fatal("the line before is still at work")
		default:
		}
		b.Close(me, old)
		(<-held)()
		if _, _, err := b.Open(t.Context(), me); err != nil {
			t.Error("after it:", err)
		}
	})
}
