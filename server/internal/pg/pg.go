// Package pg opens the one database, for each part of the program with a role that can do only its own work.
package pg

import (
	"context"
	"io/fs"

	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/jackc/pgx/v5/stdlib"
	"github.com/pressly/goose/v3"

	"github.com/0mega24/geode/server/migrations"
)

// The roles of the first migration.
const (
	Players = "geode_players"
	Owner   = "geode_owner"
	Jobs    = "geode_jobs"
)

// Open takes an empty address too; then the PG* variables of libpq say where the database is.
func Open(ctx context.Context, address, role string, most int32) (*pgxpool.Pool, error) {
	config, err := pgxpool.ParseConfig(address)
	if err != nil {
		return nil, err
	}
	config.ConnConfig.RuntimeParams["role"] = role
	config.MaxConns = most
	return pgxpool.NewWithConfig(ctx, config)
}

// Migrate brings the tables up to date, as the user who owns them. Tables that are newer than this version stay as they are.
// Before a change it saves a copy of the database in the folder copies; without one nothing changes.
func Migrate(ctx context.Context, address, copies string) error {
	return MigrateTo(ctx, address, copies, migrations.FS)
}

// MigrateTo takes the changes of the tables from any folder; a test may have those of a later version.
func MigrateTo(ctx context.Context, address, copies string, tables fs.FS) error {
	pool, err := pgxpool.New(ctx, address)
	if err != nil {
		return err
	}
	defer pool.Close()
	db := stdlib.OpenDBFromPool(pool)
	defer db.Close()
	p, err := goose.NewProvider(goose.DialectPostgres, db, tables)
	if err != nil {
		return err
	}
	version, newest, err := p.GetVersions(ctx)
	if err != nil {
		return err
	}
	// An empty database has nothing to copy.
	if version > 0 && version < newest {
		if err := saveCopy(ctx, address, copies, version); err != nil {
			return err
		}
	}
	_, err = p.Up(ctx)
	return err
}
