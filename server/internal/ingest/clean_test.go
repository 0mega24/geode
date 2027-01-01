package ingest_test

import (
	"context"
	"fmt"
	"slices"
	"testing"
	"time"

	"github.com/0mega24/geode/server/internal/ingest"
	"github.com/0mega24/geode/server/internal/message"
	"github.com/0mega24/geode/server/internal/pg"
	"github.com/0mega24/geode/server/internal/pgtest"
	"github.com/0mega24/geode/server/internal/q"
)

func TestClean(t *testing.T) {
	ctx := context.Background()
	address := pgtest.New(t)
	pool := pgtest.As(t, address, "")
	var events []message.Event
	for i, c := range []struct {
		kind, data string
		days       int
	}{
		{"stock", `{"items":{}}`, 1}, {"stock", `{"items":{}}`, 3},
		{"goals", `{"goals":[]}`, 1}, {"goals", `{"goals":[]}`, 3},
		{"gain", `{"what":"coins","name":"Coins","area":"Hub","count":1}`, 89},
		{"gain", `{"what":"coins","name":"Coins","area":"Hub","count":1}`, 91},
		{"drop", `{"name":"Apple","rarity":"RARE","area":"Hub"}`, 91},
	} {
		events = append(events, message.Event{
			ID: fmt.Sprintf("00000000-0000-4000-8000-%012d", i), Session: "00000000-0000-4000-9000-000000000001",
			At: time.Now().AddDate(0, 0, -c.days).UnixMilli(), Profile: "Apple", Kind: c.kind, Data: []byte(c.data),
		})
	}
	if _, err := ingest.Save(ctx, pgtest.As(t, address, pg.Owner), events); err != nil {
		t.Fatal(err)
	}
	if err := ingest.Clean(ctx, q.New(pgtest.As(t, address, pg.Jobs))); err != nil {
		t.Fatal(err)
	}
	rows, err := pool.Query(ctx, "SELECT kind || ' ' || round(extract(epoch FROM now() - at) / 86400) FROM events ORDER BY 1")
	if err != nil {
		t.Fatal(err)
	}
	var left []string
	for rows.Next() {
		var row string
		if err := rows.Scan(&row); err != nil {
			t.Fatal(err)
		}
		left = append(left, row)
	}
	if want := []string{"gain 89", "goals 1", "stock 1"}; !slices.Equal(left, want) {
		t.Fatal(left)
	}
	// The sums and the drops stay.
	var coins float64
	var drops int
	err = pool.QueryRow(ctx, "SELECT (SELECT sum(amount) FROM gains), (SELECT count(*) FROM drops)").Scan(&coins, &drops)
	if err != nil || coins != 2 || drops != 1 {
		t.Fatal(coins, drops, err)
	}
}
