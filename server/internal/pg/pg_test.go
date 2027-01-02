package pg_test

import (
	"errors"
	"testing"

	"github.com/jackc/pgx/v5/pgconn"

	"github.com/0mega24/geode/server/internal/pg"
	"github.com/0mega24/geode/server/internal/pgtest"
)

// A fault in one part of the server reads nothing of another.
func TestEachPartSeesItsOwn(t *testing.T) {
	address := pgtest.New(t)
	for role, tables := range map[string][]string{
		pg.Players: {"events", "sessions", "gains", "stock", "goals", "profile_latest", "progress", "prices", "v_state"},
		pg.Owner:   {"tokens", "login_key", "login_words", "shared_goals", "shared_goal_members", "profile_latest"},
		pg.Jobs:    {"tokens", "login_key", "login_words", "shared_goals", "shared_goal_members", "stock", "goals", "sessions"},
	} {
		pool := pgtest.As(t, address, role)
		for _, table := range tables {
			_, err := pool.Exec(t.Context(), "SELECT FROM "+table)
			var no *pgconn.PgError
			if !errors.As(err, &no) || no.Code != "42501" {
				t.Errorf("%s reads %s: %v", role, table, err)
			}
		}
	}
}
