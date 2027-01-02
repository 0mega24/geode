package main

import (
	"context"
	"errors"
	"log/slog"
	"net"
	"os"
	"path/filepath"
	"syscall"
	"time"

	"github.com/jackc/pgx/v5/pgxpool"
)

const (
	// reusePort is SO_REUSEPORT of Linux, which package syscall does not name.
	reusePort = 0xf
	// theJobs is the lock of Postgres for who does the jobs.
	theJobs = 40_630
)

// takeOver is for a server that is ready. In an update the one before still runs: it hears somebody at the door, and that
// says it all. From then on this one is at the door, and calls leave when the next one comes. The folder is that of the
// systemd unit, for the same user only; without one there are no updates with two.
func takeOver(ctx context.Context, leave func()) error {
	folder := os.Getenv("RUNTIME_DIRECTORY")
	if folder == "" {
		return nil
	}
	door := filepath.Join(folder, "door")
	if old, err := net.Dial("unix", door); err == nil { //nolint:noctx,gosec // a local socket never waits
		_ = old.Close()
		slog.Info("the server before this one sends its players over")
	}
	// What is left of one that is gone must not be in the way.
	if err := os.Remove(door); err != nil && !errors.Is(err, os.ErrNotExist) { //nolint:gosec // our own folder
		return err
	}
	l, err := (&net.ListenConfig{}).Listen(ctx, "unix", door)
	if err != nil {
		return err
	}
	l.(*net.UnixListener).SetUnlinkOnClose(false) //nolint:forcetypeassert // it is one; the file is that of the next one by then
	context.AfterFunc(ctx, func() { _ = l.Close() })
	go func() {
		if next, err := l.Accept(); err == nil {
			_ = next.Close()
			leave()
		}
	}()
	return nil
}

// shareAddress lets the next version listen at the same address. Only a process of the same user can.
func shareAddress(_, _ string, c syscall.RawConn) error {
	var err error
	return errors.Join(c.Control(func(fd uintptr) {
		err = syscall.SetsockoptInt(int(fd), syscall.SOL_SOCKET, reusePort, 1)
	}), err)
}

// myTurn waits until no other server does the jobs: in an update there are two for some seconds. The lock is free again
// when its connection ends, however that happens.
func myTurn(ctx context.Context, pool *pgxpool.Pool, alive func()) (*pgxpool.Conn, error) {
	conn, err := pool.Acquire(ctx)
	if err != nil {
		return nil, err
	}
	tick := time.NewTicker(time.Second)
	defer tick.Stop()
	for {
		var mine bool
		err := conn.QueryRow(ctx, "SELECT pg_try_advisory_lock($1)", theJobs).Scan(&mine)
		if mine {
			return conn, nil
		}
		alive()
		select {
		case <-ctx.Done():
			err = ctx.Err()
		case <-tick.C:
		}
		if err != nil {
			conn.Release()
			return nil, err
		}
	}
}
