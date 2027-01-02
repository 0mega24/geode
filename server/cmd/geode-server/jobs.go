package main

import (
	"bufio"
	"context"
	"errors"
	"fmt"
	"log/slog"
	"os"
	"time"

	"github.com/0mega24/geode/server/internal/ingest"
	"github.com/0mega24/geode/server/internal/jobs"
	"github.com/0mega24/geode/server/internal/pg"
	"github.com/0mega24/geode/server/internal/prices"
	"github.com/0mega24/geode/server/internal/profile"
	"github.com/0mega24/geode/server/internal/q"
)

// The lines that the jobs write to the server. What the server writes to them is the word of an event.
const (
	isAlive   = "alive"
	newPrices = "prices"
)

// runJobs is the whole work of the child: all that reads what others wrote, or takes long.
func runJobs(ctx context.Context) error {
	key, err := secret("GEODE_HYPIXEL_KEY_FILE")
	if err != nil {
		return err
	}
	pool, err := pg.Open(ctx, os.Getenv("GEODE_DB"), pg.Jobs, 3)
	if err != nil {
		return err
	}
	defer pool.Close()
	turn, err := myTurn(ctx, pool, func() { fmt.Println(isAlive) })
	if err != nil {
		return err
	}
	defer turn.Release()
	db := q.New(pool)
	take := func(context.Context, string) error { return nil }
	if player := os.Getenv("GEODE_PLAYER_UUID"); key != "" && player != "" {
		take = profile.New(db, key, player).Take
	} else {
		slog.Info("no profile pulls: GEODE_HYPIXEL_KEY_FILE and GEODE_PLAYER_UUID are not both set")
	}
	fetch := prices.NewFetcher(db)
	fetch.Alive = func() { fmt.Println(isAlive) }
	fetch.Changed = func() { fmt.Println(newPrices) }
	// How often to look. Hypixel says in lastUpdated when the data changed.
	// shortcut: the pace is a guess until it was measured on the running server.
	return doJobs(ctx, []jobs.Job{
		{Name: "items", Every: 24 * time.Hour, Do: fetch.Items},
		{Name: "bazaar", Every: time.Minute, Do: fetch.Bazaar},
		{Name: "auctions", Every: 5 * time.Minute, Do: fetch.Auctions}, // all pages, a few hundred MB an hour
		{Name: "cleaning", Every: time.Hour, Do: func(ctx context.Context) error {
			return errors.Join(ingest.Clean(ctx, db), fetch.Thin(ctx), pg.DropOldCopies(os.Getenv("GEODE_COPIES")))
		}},
	}, take)
}

// doJobs ends when the server does: then nothing holds the other end of stdin.
func doJobs(ctx context.Context, all []jobs.Job, take func(context.Context, string) error) error {
	// When memory runs out the system takes this process, not the server.
	if err := os.WriteFile("/proc/self/oom_score_adj", []byte("1000"), 0); err != nil {
		slog.Warn("the jobs do not go first when memory runs out", "err", err)
	}
	ctx, stop := context.WithCancel(ctx)
	defer stop()
	words := make(chan string)
	go func() {
		defer stop()
		for in := bufio.NewScanner(os.Stdin); in.Scan(); {
			words <- in.Text()
		}
	}()
	jobs.Run(ctx, all, words, take, func() { fmt.Println(isAlive) })
	return nil
}
