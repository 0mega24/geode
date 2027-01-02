// Package watch runs risky work in a process of its own, and starts it again when it ends or hangs. What goes wrong there,
// also with memory, does not reach this process.
package watch

import (
	"bufio"
	"context"
	"errors"
	"fmt"
	"log/slog"
	"os"
	"os/exec"
	"runtime"
	"syscall"
	"time"
)

const longestPause = time.Minute

var errSilent = errors.New("it gave no sign of life")

// Child is this same program with other words behind it. Each line that it writes is a sign of life.
type Child struct {
	Args   []string
	Silent time.Duration // after so long without a line it is killed
	Pause  time.Duration // before the first new start; then longer, up to a minute
	Heard  func(line string)
	Words  <-chan string // lines for the child
}

// Run ends with ctx, and the child with it.
func (c *Child) Run(ctx context.Context) {
	pause := c.Pause
	for {
		began := time.Now()
		err := c.once(ctx)
		if ctx.Err() != nil {
			return
		}
		if time.Since(began) > longestPause {
			pause = c.Pause
		}
		slog.Error("a child ended", "args", c.Args, "err", err, "again in", pause)
		select {
		case <-ctx.Done():
			return
		case <-time.After(pause):
		}
		pause = min(2*pause, longestPause)
	}
}

// once stays on one thread, as the child dies with the thread that started it.
func (c *Child) once(ctx context.Context) error {
	runtime.LockOSThread()
	defer runtime.UnlockOSThread()
	ctx, kill := context.WithCancelCause(ctx)
	defer kill(nil)
	program, err := os.Executable()
	if err != nil {
		return err
	}
	cmd := exec.CommandContext(ctx, program, c.Args...) //nolint:gosec // it is this program
	cmd.Stderr = os.Stderr
	cmd.SysProcAttr = &syscall.SysProcAttr{Pdeathsig: syscall.SIGKILL}
	in, err := cmd.StdinPipe()
	if err != nil {
		return err
	}
	out, err := cmd.StdoutPipe()
	if err != nil {
		return err
	}
	if err := cmd.Start(); err != nil {
		return err
	}
	go c.speak(ctx, in)
	silence := time.AfterFunc(c.Silent, func() { kill(errSilent) })
	defer silence.Stop()
	for lines := bufio.NewScanner(out); lines.Scan(); silence.Reset(c.Silent) {
		c.Heard(lines.Text())
	}
	return errors.Join(cmd.Wait(), context.Cause(ctx))
}

func (c *Child) speak(ctx context.Context, in interface{ Write([]byte) (int, error) }) {
	for {
		select {
		case <-ctx.Done():
			return
		case word := <-c.Words:
			if _, err := fmt.Fprintln(in, word); err != nil {
				return
			}
		}
	}
}
