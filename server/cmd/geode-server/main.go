// Command geode-server takes events from the mod, pulls prices and the owner's profile, and answers the mod, the
// web page and Grafana. All settings are environment variables; secrets are files named by them.
package main

import (
	"cmp"
	"context"
	"errors"
	"fmt"
	"io/fs"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"strings"
	"sync"
	"syscall"
	"time"

	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/jackc/pgx/v5/stdlib"
	"github.com/pressly/goose/v3"

	"github.com/0mega24/geode/server/internal/api"
	"github.com/0mega24/geode/server/internal/ingest"
	"github.com/0mega24/geode/server/internal/login"
	"github.com/0mega24/geode/server/internal/party"
	"github.com/0mega24/geode/server/internal/prices"
	"github.com/0mega24/geode/server/internal/profile"
	"github.com/0mega24/geode/server/internal/q"
	"github.com/0mega24/geode/server/internal/shared"
	"github.com/0mega24/geode/server/migrations"
	"github.com/0mega24/geode/server/web"
)

const shortestToken = 32

func main() {
	ctx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	err := run(ctx)
	stop()
	if err != nil {
		slog.Error("stopped", "err", err)
		os.Exit(1)
	}
}

func run(ctx context.Context) error {
	token, err := secret("GEODE_TOKEN_FILE")
	if err != nil {
		return err
	}
	if len(token) < shortestToken {
		return fmt.Errorf("GEODE_TOKEN_FILE must hold a token of %d characters or more", shortestToken)
	}
	key, err := secret("GEODE_HYPIXEL_KEY_FILE")
	if err != nil {
		return err
	}

	// An empty GEODE_DB leaves it to the PG* variables of libpq.
	pool, err := pgxpool.New(ctx, os.Getenv("GEODE_DB"))
	if err != nil {
		return err
	}
	defer pool.Close()
	if err := migrate(ctx, pool); err != nil {
		return err
	}
	db := q.New(pool)
	page, err := fs.Sub(web.FS, "dist")
	if err != nil {
		return err
	}

	// The loops end with the server too, not only with a signal, so the pool is not closed under them.
	loops, end := context.WithCancel(ctx)
	var wait sync.WaitGroup
	defer wait.Wait()
	defer end()
	a := &api.API{Pool: pool, DB: db, Prices: prices.New(db), Token: token, Web: page}
	wait.Go(func() { a.Prices.Run(loops) })
	wait.Go(func() { clean(loops, db, a.Prices) })
	if player := os.Getenv("GEODE_PLAYER_UUID"); key != "" && player != "" {
		a.Profile = profile.New(db, key, player)
		wait.Go(func() { a.Profile.Run(loops) })
	} else {
		slog.Info("no profile pulls: GEODE_HYPIXEL_KEY_FILE and GEODE_PLAYER_UUID are not both set")
	}

	if address, players := os.Getenv("GEODE_ADDRESS"), os.Getenv("GEODE_PLAYERS"); address != "" && players != "" {
		// Only the test of the mod's own client sets GEODE_MOJANG.
		mojang := cmp.Or(os.Getenv("GEODE_MOJANG"), login.Mojang)
		a.Login = login.New(db, address, mojang, strings.Fields(players))
		a.Party = party.New()
		a.Shared = &shared.Service{Pool: pool, Plays: a.Login.Plays}
		a.Closing = loops
	} else {
		slog.Info("no players together: GEODE_ADDRESS and GEODE_PLAYERS are not both set")
	}

	listen := os.Getenv("GEODE_LISTEN")
	if listen == "" {
		listen = "127.0.0.1:8077"
	}
	server := &http.Server{
		Addr: listen, Handler: a.Handler(),
		ReadHeaderTimeout: 5 * time.Second, ReadTimeout: 30 * time.Second, WriteTimeout: 60 * time.Second,
	}
	failed := make(chan error, 1)
	go func() { failed <- server.ListenAndServe() }()
	slog.Info("listening", "address", listen)
	select {
	case err := <-failed:
		return err
	case <-ctx.Done():
	}
	last, cancel := context.WithTimeout(context.WithoutCancel(ctx), 10*time.Second)
	defer cancel()
	if err := server.Shutdown(last); err != nil && !errors.Is(err, http.ErrServerClosed) {
		return err
	}
	return nil
}

// clean drops and thins old data, at the start and then each hour.
func clean(ctx context.Context, db *q.Queries, p *prices.Service) {
	tick := time.NewTicker(time.Hour)
	defer tick.Stop()
	for {
		if err := errors.Join(ingest.Clean(ctx, db), p.Thin(ctx)); err != nil {
			slog.Error("old data not cleaned", "err", err)
		}
		select {
		case <-ctx.Done():
			return
		case <-tick.C:
		}
	}
}

func migrate(ctx context.Context, pool *pgxpool.Pool) error {
	db := stdlib.OpenDBFromPool(pool)
	defer db.Close()
	p, err := goose.NewProvider(goose.DialectPostgres, db, migrations.FS)
	if err != nil {
		return err
	}
	_, err = p.Up(ctx)
	return err
}

// secret reads the file that the variable names; empty when the variable is not set.
func secret(name string) (string, error) {
	path := os.Getenv(name)
	if path == "" {
		return "", nil
	}
	text, err := os.ReadFile(path) //nolint:gosec // whoever starts the server names the file
	if err != nil {
		// The path may be the secret itself, put there by mistake.
		if inner, is := errors.AsType[*fs.PathError](err); is {
			err = inner.Err
		}
		return "", fmt.Errorf("the file of %s: %w", name, err)
	}
	return strings.TrimSpace(string(text)), nil
}
