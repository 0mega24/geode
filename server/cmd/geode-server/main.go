// Command geode-server is where players meet, and the home server of its owner. `geode-server jobs` is the child that it
// starts for prices and the owner's profile. All settings are environment variables; secrets are files named by them.
package main

import (
	"cmp"
	"context"
	"errors"
	"fmt"
	"io/fs"
	"log/slog"
	"net"
	"net/http"
	"net/netip"
	"os"
	"os/signal"
	"slices"
	"strings"
	"sync"
	"syscall"
	"time"

	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/0mega24/geode/server/internal/api"
	"github.com/0mega24/geode/server/internal/bus"
	"github.com/0mega24/geode/server/internal/login"
	"github.com/0mega24/geode/server/internal/party"
	"github.com/0mega24/geode/server/internal/pg"
	"github.com/0mega24/geode/server/internal/prices"
	"github.com/0mega24/geode/server/internal/q"
	"github.com/0mega24/geode/server/internal/shared"
	"github.com/0mega24/geode/server/internal/watch"
)

const shortestToken = 32

// The child writes more often than this, unless a job hangs. The longest fetch ends after 30 seconds.
var silent = 90 * time.Second

func main() {
	ctx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	do := run
	if slices.Equal(os.Args[1:], []string{"jobs"}) {
		do = runJobs
	}
	err := do(ctx)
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
	// An empty GEODE_DB leaves it to the PG* variables of libpq.
	database := os.Getenv("GEODE_DB")
	if err := pg.Migrate(ctx, database, os.Getenv("GEODE_COPIES")); err != nil {
		return err
	}
	// Two pools, so that slow pages of the owner never take the connections of players.
	owner, err := pg.Open(ctx, database, pg.Owner, 4)
	if err != nil {
		return err
	}
	defer owner.Close()
	players, err := pg.Open(ctx, database, pg.Players, 16)
	if err != nil {
		return err
	}
	defer players.Close()

	// The rest ends with the server too, not only with a signal, so the pools are not closed under it.
	ctx, end := context.WithCancel(ctx)
	// The next version is there: the jobs are its own now, and the players go over.
	moving, leave := context.WithCancel(ctx)
	defer leave()
	var wait sync.WaitGroup
	defer wait.Wait()
	defer end()
	words := make(chan string, 1)
	board := prices.NewBoard(q.New(owner))
	readPrices(ctx, board)
	child := watch.Child{Args: []string{"jobs"}, Silent: silent, Pause: time.Second, Words: words, Heard: func(line string) {
		if line == newPrices {
			readPrices(ctx, board)
		}
	}}
	wait.Go(func() { child.Run(moving) })

	home := &api.Home{Pool: owner, Prices: board, Token: token, Words: words}
	homeAt := cmp.Or(os.Getenv("GEODE_LISTEN_HOME"), "127.0.0.1:8077")
	servers := []*http.Server{listener(homeAt, home.Handler())}
	if address, accounts := os.Getenv("GEODE_ADDRESS"), os.Getenv("GEODE_PLAYERS"); address != "" && accounts != "" {
		open, err := forPlayers(ctx, moving, players, address, strings.Fields(accounts))
		if err != nil {
			return err
		}
		servers = append(servers, listener(cmp.Or(os.Getenv("GEODE_LISTEN_PLAYERS"), "127.0.0.1:8078"), open.Handler()))
	} else {
		slog.Info("no players together: GEODE_ADDRESS and GEODE_PLAYERS are not both set")
	}
	return serve(ctx, moving, leave, servers)
}

func forPlayers(ctx, moving context.Context, pool *pgxpool.Pool, address string, accounts []string) (*api.Players, error) {
	db := q.New(pool)
	key, err := login.Key(ctx, db)
	if err != nil {
		return nil, err
	}
	// Only the test of the mod's own client sets GEODE_MOJANG.
	mojang := cmp.Or(os.Getenv("GEODE_MOJANG"), login.Mojang)
	plays := login.Plays(accounts, strings.Fields(os.Getenv("GEODE_BANNED")))
	in := login.New(pool, key, address, mojang, plays)
	proxies := strings.Fields(os.Getenv("GEODE_PROXIES"))
	for _, proxy := range proxies {
		if _, err := netip.ParsePrefix(proxy); err != nil {
			return nil, fmt.Errorf("GEODE_PROXIES: %w", err)
		}
	}
	behind := os.Getenv("GEODE_BEHIND")
	if !api.IsName(behind) {
		return nil, errors.New("GEODE_BEHIND must be the name of a company: 40 letters, digits, spaces, dots and lines at most")
	}
	lines := bus.New()
	return &api.Players{
		Pool: pool, Proxies: proxies, Behind: behind, Login: in, Bus: lines, Party: party.New(lines.Wake),
		Shared: &shared.Service{Pool: pool, Plays: plays}, Closing: ctx, Moving: moving,
	}, nil
}

func readPrices(ctx context.Context, board *prices.Board) {
	ctx, stop := context.WithTimeout(ctx, 10*time.Second)
	defer stop()
	if err := board.Read(ctx); err != nil {
		slog.Error("no saved prices", "err", err)
	}
}

func listener(address string, h http.Handler) *http.Server {
	return &http.Server{
		Addr: address, Handler: h,
		ReadHeaderTimeout: 5 * time.Second, ReadTimeout: 30 * time.Second, WriteTimeout: 60 * time.Second,
	}
}

// serve ends all servers when ctx ends or one of them fails. When the players are moving it listens no more, and gives them
// the time to go.
func serve(ctx, moving context.Context, leave func(), servers []*http.Server) error {
	failed := make(chan error, len(servers))
	for _, s := range servers {
		l, err := (&net.ListenConfig{Control: shareAddress}).Listen(ctx, "tcp", s.Addr)
		if err != nil {
			return err
		}
		go func() { failed <- s.Serve(l) }()
		slog.Info("listening", "address", s.Addr)
	}
	notify("READY=1")
	if err := takeOver(ctx, leave); err != nil {
		return err
	}
	go watchdog(ctx, servers[0].Addr)
	select {
	case err := <-failed:
		return err
	case <-moving.Done():
	}
	last, cancel := context.WithTimeout(context.WithoutCancel(ctx), 10*time.Second)
	defer cancel()
	var all error
	for _, s := range servers {
		if err := s.Shutdown(last); err != nil && !errors.Is(err, http.ErrServerClosed) {
			all = errors.Join(all, err)
		}
	}
	select {
	case <-ctx.Done():
	case <-time.After(api.LeaveWithin + time.Second):
	}
	return all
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
