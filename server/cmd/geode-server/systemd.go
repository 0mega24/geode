package main

import (
	"context"
	"log/slog"
	"net"
	"net/http"
	"os"
	"strconv"
	"time"
)

// notify tells systemd how we are. Without systemd it does nothing.
func notify(state string) {
	socket := os.Getenv("NOTIFY_SOCKET")
	if socket == "" {
		return
	}
	conn, err := net.Dial("unixgram", socket) //nolint:noctx,gosec // systemd names it, and a local socket never waits
	if err == nil {
		_, err = conn.Write([]byte(state))
		_ = conn.Close()
	}
	if err != nil {
		slog.Error("systemd does not hear us", "err", err)
	}
}

// watchdog gives systemd a sign of life as long as the server answers a request. What the answer says does not matter:
// a new start of the server brings no lost database back.
func watchdog(ctx context.Context, address string) {
	micros, err := strconv.ParseInt(os.Getenv("WATCHDOG_USEC"), 10, 64)
	if err != nil || micros <= 0 {
		return
	}
	every := time.Duration(micros) * time.Microsecond / 3
	client := http.Client{Timeout: every}
	for tick := time.NewTicker(every); ; {
		r, err := http.NewRequestWithContext(ctx, http.MethodGet, "http://"+address+"/healthz", nil) //nolint:gosec // our own address
		if err != nil {
			slog.Error("no watchdog", "err", err)
			return
		}
		if answer, err := client.Do(r); err == nil { //nolint:gosec // our own address
			_ = answer.Body.Close()
			notify("WATCHDOG=1")
		}
		select {
		case <-ctx.Done():
			return
		case <-tick.C:
		}
	}
}
