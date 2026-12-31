// Package pgtest gives each test an empty database with the schema of the server.
package pgtest

import (
	"context"
	"fmt"
	"math/rand/v2"
	"os"
	"testing"

	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/jackc/pgx/v5/stdlib"
	"github.com/pressly/goose/v3"

	"github.com/0mega24/geode/server/migrations"
)

// New skips the test without GEODE_TEST_DB; `make check server` sets it.
func New(t *testing.T) *pgxpool.Pool {
	t.Helper()
	url := os.Getenv("GEODE_TEST_DB")
	if url == "" {
		t.Skip("GEODE_TEST_DB is not set")
	}
	ctx := context.Background()
	admin, err := pgxpool.New(ctx, url)
	must(t, err)
	name := fmt.Sprintf("test_%d", rand.Uint64())
	_, err = admin.Exec(ctx, "CREATE DATABASE "+name)
	must(t, err)
	config, err := pgxpool.ParseConfig(url)
	must(t, err)
	config.ConnConfig.Database = name
	// So few that a request which holds one while it waits is found, and that many tests at once fit into one Postgres.
	config.MaxConns = 2
	pool, err := pgxpool.NewWithConfig(ctx, config)
	must(t, err)
	t.Cleanup(func() {
		pool.Close()
		_, _ = admin.Exec(ctx, "DROP DATABASE "+name+" WITH (FORCE)")
		admin.Close()
	})
	db := stdlib.OpenDBFromPool(pool)
	defer db.Close()
	p, err := goose.NewProvider(goose.DialectPostgres, db, migrations.FS)
	must(t, err)
	_, err = p.Up(ctx)
	must(t, err)
	return pool
}

func must(t *testing.T, err error) {
	t.Helper()
	if err != nil {
		t.Fatal(err)
	}
}
