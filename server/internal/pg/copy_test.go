package pg_test

import (
	"bytes"
	"context"
	"fmt"
	"io/fs"
	"math/rand/v2"
	"net/url"
	"os"
	"os/exec"
	"path/filepath"
	"strconv"
	"testing"
	"testing/fstest"
	"time"

	"github.com/0mega24/geode/server/internal/pg"
	"github.com/0mega24/geode/server/internal/pgtest"
	"github.com/0mega24/geode/server/migrations"
)

// loses who is signed in.
const loses = "DELETE FROM tokens;"

// later has the tables of a version with more changes.
func later(t *testing.T, changes ...string) fs.FS {
	t.Helper()
	all := fstest.MapFS{}
	for n, change := range changes {
		all[fmt.Sprintf("%d_later.sql", 90001+n)] = &fstest.MapFile{Data: []byte("-- +goose Up\n" + change + "\n")}
	}
	files, _ := fs.Glob(migrations.FS, "*.sql")
	for _, name := range files {
		text, err := migrations.FS.ReadFile(name)
		if err != nil {
			t.Fatal(err)
		}
		all[name] = &fstest.MapFile{Data: text}
	}
	return all
}

func signedIn(t *testing.T, address string) int {
	t.Helper()
	var n int
	if err := pgtest.As(t, address, "").QueryRow(t.Context(), "SELECT count(*) FROM tokens").Scan(&n); err != nil {
		t.Fatal(err)
	}
	return n
}

func copies(t *testing.T, folder string) []string {
	t.Helper()
	files, err := filepath.Glob(filepath.Join(folder, "*"))
	if err != nil {
		t.Fatal(err)
	}
	return files
}

func TestCopyBeforeTheTablesChange(t *testing.T) {
	address, folder := pgtest.New(t), t.TempDir()
	owner := pgtest.As(t, address, "")
	if _, err := owner.Exec(t.Context(), "INSERT INTO tokens VALUES (gen_random_uuid(), 'a', now())"); err != nil {
		t.Fatal(err)
	}
	if err := pg.Migrate(t.Context(), address, folder); err != nil || len(copies(t, folder)) > 0 {
		t.Fatalf("a start without a change of the tables: %v, %v", err, copies(t, folder))
	}
	if err := pg.MigrateTo(t.Context(), address, folder, later(t, loses)); err != nil {
		t.Fatal(err)
	}
	files := copies(t, folder)
	if len(files) != 1 || signedIn(t, address) != 0 {
		t.Fatalf("copies: %v, signed in after the wrong change: %d", files, signedIn(t, address))
	}
	if about, err := os.Stat(files[0]); err != nil || about.Mode().Perm() != 0o600 {
		t.Errorf("others can read the copy: %v, %v", about, err)
	}

	again, err := url.Parse(address)
	if err != nil {
		t.Fatal(err)
	}
	again.Path = "/back_" + strconv.FormatUint(rand.Uint64(), 10)
	if _, err := owner.Exec(t.Context(), "CREATE DATABASE "+again.Path[1:]); err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() {
		_, _ = pgtest.As(t, address, "").Exec(context.Background(), "DROP DATABASE "+again.Path[1:]+" WITH (FORCE)")
	})
	restore := exec.CommandContext(t.Context(), "pg_restore", "--single-transaction", "--dbname="+again.String(), files[0])
	if said, err := restore.CombinedOutput(); err != nil {
		t.Fatalf("%v: %s", err, said)
	}
	if err := pg.Migrate(t.Context(), again.String(), ""); err != nil {
		t.Errorf("the version before on its own tables: %v", err)
	}
	if n := signedIn(t, again.String()); n != 1 {
		t.Errorf("signed in after the way back: %d", n)
	}
	if _, err := pgtest.As(t, again.String(), pg.Players).Exec(t.Context(), "SELECT FROM tokens"); err != nil {
		t.Errorf("the rights are not back: %v", err)
	}
}

func TestNoCopyNoChange(t *testing.T) {
	address, folder := pgtest.New(t), t.TempDir()
	if _, err := pgtest.As(t, address, "").Exec(t.Context(), "INSERT INTO tokens VALUES (gen_random_uuid(), 'a', now())"); err != nil {
		t.Fatal(err)
	}
	for what, change := range map[string]func() string{
		"no folder is named":   func() string { return "" },
		"the folder is gone":   func() string { return filepath.Join(folder, "gone") },
		"pg_dump is not there": func() string { t.Setenv("PATH", folder); return folder },
	} {
		if err := pg.MigrateTo(t.Context(), address, change(), later(t, loses)); err == nil {
			t.Errorf("%s, and nobody says so", what)
		}
		if n := signedIn(t, address); n != 1 {
			t.Fatalf("%s, and the tables changed", what)
		}
	}
	if left := copies(t, folder); len(left) > 0 {
		t.Errorf("half a copy stays: %v", left)
	}
}

// systemd starts a server that fails again and again.
func TestChangeThatFails(t *testing.T) {
	address, folder := pgtest.New(t), t.TempDir()
	if _, err := pgtest.As(t, address, "").Exec(t.Context(), "INSERT INTO tokens VALUES (gen_random_uuid(), 'a', now())"); err != nil {
		t.Fatal(err)
	}
	var first []byte
	for range 3 {
		if err := pg.MigrateTo(t.Context(), address, folder, later(t, "CREATE TABLE more ();", loses+" SELECT 1/0;")); err == nil {
			t.Fatal("the change went in")
		}
		files := copies(t, folder)
		if first == nil && len(files) == 1 {
			first, _ = os.ReadFile(files[0])
		}
		if len(files) > 2 {
			t.Fatalf("a copy more with each start: %v", files)
		}
	}
	files := copies(t, folder)
	if len(files) != 2 || filepath.Base(files[1]) != "tables-90001.dump" {
		t.Fatalf("one copy from before each change: %v", files)
	}
	if now, err := os.ReadFile(files[0]); err != nil || len(first) == 0 || !bytes.Equal(first, now) {
		t.Errorf("the copy from before the first change is another one: %v", err)
	}
	if n := signedIn(t, address); n != 1 {
		t.Errorf("signed in: %d", n)
	}
}

// Half a change would leave tables that no version knows, and the next start would copy those over the good copy.
func TestEachChangeIsWhole(t *testing.T) {
	files, _ := fs.Glob(migrations.FS, "*.sql")
	for _, name := range files {
		if text, err := migrations.FS.ReadFile(name); err != nil || bytes.Contains(text, []byte("NO TRANSACTION")) {
			t.Errorf("%s is not one transaction: %v", name, err)
		}
	}
}

func TestDropOldCopies(t *testing.T) {
	folder := t.TempDir()
	for name, days := range map[string]int{"tables-1.dump": 31, "tables-2.dump.part": 31, "tables-3.dump": 29, "other": 99} {
		path, at := filepath.Join(folder, name), time.Now().AddDate(0, 0, -days)
		if err := os.WriteFile(path, nil, 0o600); err != nil {
			t.Fatal(err)
		}
		if err := os.Chtimes(path, at, at); err != nil {
			t.Fatal(err)
		}
	}
	if err := pg.DropOldCopies(folder); err != nil {
		t.Fatal(err)
	}
	left := copies(t, folder)
	if len(left) != 2 || filepath.Base(left[0]) != "other" || filepath.Base(left[1]) != "tables-3.dump" {
		t.Errorf("left: %v", left)
	}
}
