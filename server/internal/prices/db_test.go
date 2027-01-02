package prices

import (
	"context"
	"encoding/json"
	"testing"

	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/0mega24/geode/server/internal/pg"
	"github.com/0mega24/geode/server/internal/pgtest"
	"github.com/0mega24/geode/server/internal/q"
)

func service(t *testing.T) (*pgxpool.Pool, *Fetcher) {
	t.Helper()
	address := pgtest.New(t)
	return pgtest.As(t, address, ""), NewFetcher(q.New(pgtest.As(t, address, pg.Jobs)))
}

func save(t *testing.T, s *Fetcher, offers map[string]offer) {
	t.Helper()
	ctx := context.Background()
	if err := s.saveBazaar(ctx, offers); err != nil {
		t.Fatal(err)
	}
	if err := s.keep(ctx); err != nil {
		t.Fatal(err)
	}
}

// versions changes when a row is written, also with the same values.
func versions(t *testing.T, pool *pgxpool.Pool) string {
	t.Helper()
	var v string
	err := pool.QueryRow(context.Background(), `SELECT (SELECT string_agg(xmin::text, ',' ORDER BY item) FROM prices)
		|| ' ' || (SELECT string_agg(xmin::text, ',' ORDER BY item, hour) FROM price_hours)`).Scan(&v)
	if err != nil {
		t.Fatal(err)
	}
	return v
}

func TestSamePriceIsNotWrittenAgain(t *testing.T) {
	pool, s := service(t)
	offers := map[string]offer{"LEATHER": {Buy: 3, Sell: 2}}
	save(t, s, offers)
	first := versions(t, pool)
	save(t, s, offers)
	if again := versions(t, pool); again != first {
		t.Fatalf("written again: %s, then %s", first, again)
	}
}

func TestOldHoursBecomeDays(t *testing.T) {
	ctx := context.Background()
	pool, s := service(t)
	_, err := pool.Exec(ctx, `INSERT INTO price_hours (item, hour, sell)
		SELECT 'LEATHER', date_trunc('day', now()) - make_interval(days => d) + make_interval(hours => h), 1
		FROM unnest(ARRAY[2, 20]) d, generate_series(0, 23) h`)
	if err != nil {
		t.Fatal(err)
	}
	save(t, s, map[string]offer{"APPLE": {Sell: 1}})
	if err := s.Thin(ctx); err != nil {
		t.Fatal(err)
	}
	var near, far int
	err = pool.QueryRow(ctx, `SELECT count(*) FILTER (WHERE hour > now() - interval '14 days'),
		count(*) FILTER (WHERE hour < now() - interval '14 days') FROM price_hours WHERE item = 'LEATHER'`).Scan(&near, &far)
	if err != nil || near != 24 || far != 1 {
		t.Fatal(near, far, err)
	}
}

func TestItemWithoutOffersHasItsAge(t *testing.T) {
	pool, s := service(t)
	board := NewBoard(q.New(pool))
	s.Changed = func() {
		if err := board.Read(t.Context()); err != nil {
			t.Error(err)
		}
	}
	save(t, s, map[string]offer{"LEATHER": {Sell: 2}, "APPLE": {Sell: 1}})
	save(t, s, map[string]offer{"APPLE": {Sell: 1}})
	var got struct {
		Prices map[string]struct{ Since int64 }
	}
	if err := json.Unmarshal(board.List().Body, &got); err != nil {
		t.Fatal(err)
	}
	if got.Prices["LEATHER"].Since == 0 || got.Prices["APPLE"].Since != 0 {
		t.Fatal(string(board.List().Body))
	}
}
