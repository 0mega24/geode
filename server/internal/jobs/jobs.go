// Package jobs does the risky work of the server, one job after the other, in a process of its own.
package jobs

import (
	"context"
	"fmt"
	"log/slog"
	"runtime/debug"
	"time"
)

const (
	looksEvery = 5 * time.Second
	retryAfter = 10 * time.Minute // for a job that has its next turn only later
)

type Job struct {
	Name  string
	Every time.Duration
	Do    func(context.Context) error
}

// Run calls alive between the jobs and never beside them, so a job that hangs makes it silent. take gets the words of
// the server.
func Run(ctx context.Context, all []Job, words <-chan string, take func(context.Context, string) error, alive func()) {
	next := make([]time.Time, len(all))
	tick := time.NewTicker(looksEvery)
	defer tick.Stop()
	for {
		for i, job := range all {
			now := time.Now()
			if now.Before(next[i]) {
				continue
			}
			alive()
			next[i] = now.Add(job.Every)
			if !do(ctx, job) {
				next[i] = now.Add(min(job.Every, retryAfter))
			}
		}
		alive()
		select {
		case <-ctx.Done():
			return
		case <-tick.C:
		case word := <-words:
			do(ctx, Job{Name: word, Do: func(ctx context.Context) error { return take(ctx, word) }})
		}
	}
}

// do keeps the panic of one job away from the others.
func do(ctx context.Context, job Job) (good bool) {
	defer func() {
		if what := recover(); what != nil {
			slog.Error("a job panicked", "job", job.Name, "err", fmt.Sprint(what), "stack", string(debug.Stack()))
		}
	}()
	if err := job.Do(ctx); err != nil {
		slog.Warn("a job failed", "job", job.Name, "err", err)
		return false
	}
	return true
}
