package jobs

import (
	"context"
	"errors"
	"testing"
	"testing/synctest"
	"time"
)

// What one job does wrong costs the others nothing, and each has its own pace.
func TestEachJobHasItsTurns(t *testing.T) {
	synctest.Test(t, func(t *testing.T) {
		ctx, stop := context.WithCancel(t.Context())
		turns := map[string]int{}
		job := func(name string, every time.Duration, end func() error) Job {
			return Job{name, every, func(context.Context) error { turns[name]++; return end() }}
		}
		words := make(chan string, 1)
		take := func(_ context.Context, word string) error { turns[word]++; panic("a bad word") }
		go Run(ctx, []Job{
			job("panics", time.Minute, func() error { panic("odd answer") }),
			job("fails, and is soon due", time.Minute, func() error { return errors.New("no answer") }),
			job("fails, and is due tomorrow", 24*time.Hour, func() error { return errors.New("no answer") }),
			job("is due tomorrow", 24*time.Hour, func() error { return nil }),
		}, words, take, func() {})
		words <- "state"
		time.Sleep(30*time.Minute - time.Second)
		stop()
		synctest.Wait()
		for name, want := range map[string]int{
			"panics": 30, "fails, and is soon due": 30, "fails, and is due tomorrow": 3, "is due tomorrow": 1, "state": 1,
		} {
			if turns[name] != want {
				t.Errorf("%s: %d turns, want %d", name, turns[name], want)
			}
		}
	})
}
