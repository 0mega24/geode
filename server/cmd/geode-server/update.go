package main

import (
	"bufio"
	"context"
	"errors"
	"fmt"
	"log/slog"
	"os"
	"os/exec"
	"strconv"
	"syscall"
	"time"

	"github.com/jackc/pgx/v5/pgxpool"
)

const (
	// takeOverTime is for a start with new tables in it.
	takeOverTime = time.Minute
	// readyAt names the file to which a new server writes that it is ready.
	readyAt = "GEODE_READY"
	isReady = "ready"
	// reusePort is SO_REUSEPORT of Linux, which package syscall does not name.
	reusePort = 0xf
	// theJobs is the lock of Postgres for who does the jobs.
	theJobs = 40_630
)

// takeOver starts this version beside the one that runs, whose process is MAINPID. Both listen at the same address. Only
// when the new one is ready the old one sends its players over and ends. Else the old one goes on as if nothing was.
func takeOver(ctx context.Context) error {
	old, err := strconv.Atoi(os.Getenv("MAINPID"))
	if err != nil || old <= 1 {
		return errors.New("MAINPID must be the process of the running server")
	}
	program, err := os.Executable()
	if err != nil {
		return err
	}
	in, out, err := os.Pipe()
	if err != nil {
		return err
	}
	defer in.Close()
	cmd := exec.Command(program) //nolint:gosec,noctx // it is this program, and it lives on
	cmd.Stdout, cmd.Stderr, cmd.ExtraFiles = os.Stdout, os.Stderr, []*os.File{out}
	cmd.Env = append(os.Environ(), readyAt+"=3") // the first of ExtraFiles
	err = cmd.Start()
	_ = out.Close()
	if err != nil {
		return err
	}
	defer context.AfterFunc(ctx, func() { _ = in.Close() })()
	_ = in.SetReadDeadline(time.Now().Add(takeOverTime))
	if said := bufio.NewScanner(in); !said.Scan() || said.Text() != isReady {
		_ = cmd.Process.Kill()
		return fmt.Errorf("the new server does not start, and the old one goes on: %w", errors.Join(said.Err(), cmd.Wait()))
	}
	notify(fmt.Sprintf("MAINPID=%d", cmd.Process.Pid))
	slog.Info("the new server takes over", "old", old, "new", cmd.Process.Pid)
	return syscall.Kill(old, syscall.SIGUSR1)
}

// ready tells who started this server that it listens.
func ready() {
	notify("READY=1")
	file, err := strconv.Atoi(os.Getenv(readyAt))
	if err != nil {
		return
	}
	out := os.NewFile(uintptr(file), readyAt)
	defer out.Close()
	if _, err := fmt.Fprintln(out, isReady); err != nil {
		slog.Error("nobody hears that we are ready", "err", err)
	}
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
