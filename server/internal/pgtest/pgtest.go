// Package pgtest gives each test an empty database with the schema of the server.
package pgtest

import (
	"context"
	"fmt"
	"io/fs"
	"math/rand/v2"
	"net/url"
	"os"
	"testing"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/0mega24/geode/server/internal/pg"
	"github.com/0mega24/geode/server/migrations"
)

// few connections, so that a request which holds one while it waits is found, and many tests fit into one Postgres.
const few = 2

// New gives the address of the database. It skips the test without GEODE_TEST_DB; `make check server` sets it.
// GEODE_TEST_TABLES names a folder with the tables of a later version; scripts/server-back uses it.
func New(tb testing.TB) string {
	tb.Helper()
	address := os.Getenv("GEODE_TEST_DB")
	if address == "" {
		tb.Skip("GEODE_TEST_DB is not set")
	}
	ctx := context.Background()
	admin, err := pgx.Connect(ctx, address)
	must(tb, err)
	name := fmt.Sprintf("test_%d", rand.Uint64())
	_, err = admin.Exec(ctx, "CREATE DATABASE "+name)
	must(tb, err)
	tb.Cleanup(func() {
		_, _ = admin.Exec(ctx, "DROP DATABASE "+name+" WITH (FORCE)")
		_ = admin.Close(ctx)
	})
	own, err := url.Parse(address)
	must(tb, err)
	own.Path = "/" + name
	// The roles belong to all databases, and two migrations at once would make them twice.
	_, err = admin.Exec(ctx, "SELECT pg_advisory_lock(1)")
	must(tb, err)
	var tables fs.FS = migrations.FS
	if newer := os.Getenv("GEODE_TEST_TABLES"); newer != "" {
		tables = os.DirFS(newer)
	}
	must(tb, pg.MigrateTo(ctx, own.String(), "", tables))
	_, err = admin.Exec(ctx, "SELECT pg_advisory_unlock(1)")
	must(tb, err)
	return own.String()
}

// As opens the database with the role of one part of the server, or as its owner when the role is empty.
func As(tb testing.TB, address, role string) *pgxpool.Pool {
	tb.Helper()
	if role == "" {
		role = "none"
	}
	pool, err := pg.Open(context.Background(), address, role, few)
	must(tb, err)
	tb.Cleanup(pool.Close)
	return pool
}

func must(tb testing.TB, err error) {
	tb.Helper()
	if err != nil {
		tb.Fatal(err)
	}
}
