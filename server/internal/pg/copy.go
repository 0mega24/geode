package pg

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"time"
)

// kept is how long a copy stays. It still has what a player has deleted since, and the mod tells players this time.
const kept = 30 * 24 * time.Hour

// saveCopy writes all of the database to a file that only the server's user reads. pg_restore reads it into an empty
// database; server/nix/test.nix shows the whole way back. There is one file for each version of the tables: a start that
// fails is tried again every few seconds, and must not fill the disk.
func saveCopy(ctx context.Context, address, folder string, version int64) error {
	if folder == "" {
		return errors.New("the tables change, and GEODE_COPIES names no folder for a copy of the database before that")
	}
	path := filepath.Join(folder, fmt.Sprintf("tables-%d.dump", version))
	// Written beside and moved, so a file with this name is whole.
	part, err := os.OpenFile(path+".part", os.O_CREATE|os.O_TRUNC|os.O_WRONLY, 0o600) //nolint:gosec // our own folder
	if err != nil {
		return err
	}
	defer os.Remove(part.Name())
	defer part.Close()
	var said strings.Builder
	dump := exec.CommandContext(ctx, "pg_dump", "--format=custom", "--dbname="+address) //nolint:gosec // our own setting
	dump.Stdout, dump.Stderr = part, &said
	if err := dump.Run(); err != nil {
		return fmt.Errorf("no copy of the database, so the tables stay as they are: %w: %s", err, said.String())
	}
	if err := errors.Join(part.Sync(), part.Close()); err != nil {
		return err
	}
	if err := os.Rename(part.Name(), path); err != nil {
		return err
	}
	slog.Info("saved a copy of the database before its tables change", "file", path)
	return nil
}

// DropOldCopies also takes what was left half written.
func DropOldCopies(folder string) error {
	files, err := filepath.Glob(filepath.Join(folder, "tables-*.dump*"))
	if err != nil || folder == "" {
		return err
	}
	for _, file := range files {
		about, e := os.Stat(file)
		if e == nil && time.Since(about.ModTime()) > kept {
			e = os.Remove(file)
		}
		err = errors.Join(err, e)
	}
	return err
}
