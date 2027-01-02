// Package grafana_test asks the database what the dashboards ask, on made-up data.
package grafana_test

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"regexp"
	"strings"
	"testing"
	"testing/fstest"

	"github.com/jackc/pgx/v5"

	"github.com/0mega24/geode/server/internal/api"
	"github.com/0mega24/geode/server/internal/pg"
	"github.com/0mega24/geode/server/internal/pgtest"
	"github.com/0mega24/geode/server/internal/prices"
	"github.com/0mega24/geode/server/internal/q"
)

var timeFilter = regexp.MustCompile(`\$__timeFilter\((\w+)\)`)

// filled is what Grafana would send.
var filled = strings.NewReplacer(
	"$profile", "Apple", "'$item'", "'LEATHER'", "$what", "'item','points','kill','coins'",
	"$name", "'Leather','Diamond'")

type target struct {
	RawSQL string `json:"rawSql"`
	Expr   string `json:"expr"`
}

func TestEveryPanelHasData(t *testing.T) {
	url := os.Getenv("GEODE_TEST_DB")
	if url == "" {
		t.Skip("GEODE_TEST_DB is not set")
	}
	ctx := context.Background()
	// The migration lets this role read the views, so it must be there first, as on the real machine.
	admin, err := pgx.Connect(ctx, url)
	if err != nil {
		t.Fatal(err)
	}
	defer admin.Close(ctx)
	if _, err := admin.Exec(ctx, "CREATE ROLE geode_read; GRANT geode_read TO CURRENT_USER"); err != nil && !strings.Contains(err.Error(), "already exists") {
		t.Fatal(err)
	}
	address := pgtest.New(t)
	pool := pgtest.As(t, address, "")
	demo, err := os.ReadFile("testdata/demo.sql")
	if err != nil {
		t.Fatal(err)
	}
	conn, err := pool.Acquire(ctx)
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Release()
	if _, err := conn.Exec(ctx, string(demo)); err != nil {
		t.Fatal(err)
	}

	owner := pgtest.As(t, address, pg.Owner)
	page := httptest.NewRecorder()
	ask := httptest.NewRequest(http.MethodGet, "/metrics", nil)
	ask.Header.Set("Authorization", "Bearer test")
	(&api.Home{Pool: owner, Prices: prices.NewBoard(q.New(owner)), Token: "test", Web: fstest.MapFS{}}).Handler().ServeHTTP(page, ask)
	metrics := page.Body.String()
	// For the pictures of the live dashboard.
	if to := os.Getenv("GEODE_METRICS_OUT"); to != "" {
		if err := os.WriteFile(to, []byte(metrics), 0o600); err != nil {
			t.Fatal(err)
		}
	}

	if _, err := conn.Exec(ctx, "SET ROLE geode_read"); err != nil {
		t.Fatal(err)
	}
	defer func() { _, _ = conn.Exec(ctx, "RESET ROLE") }()
	files, err := filepath.Glob("dashboards/*.json")
	if err != nil || len(files) == 0 {
		t.Fatal(files, err)
	}
	for _, file := range files {
		var d struct {
			Panels []struct {
				Title   string
				Targets []target
			}
			Templating struct {
				List []struct{ Name, Query string }
			}
		}
		text, err := os.ReadFile(file)
		if err == nil {
			err = json.Unmarshal(text, &d)
		}
		if err != nil {
			t.Fatal(file, err)
		}
		asks := map[string]target{}
		for _, v := range d.Templating.List {
			asks["variable "+v.Name] = target{RawSQL: v.Query}
		}
		for _, p := range d.Panels {
			for _, x := range p.Targets {
				asks[p.Title] = x
			}
		}
		for title, x := range asks {
			if x.Expr != "" {
				// The age of the prices needs a price pull, which no test does.
				name := regexp.MustCompile(`geode_\w+`).FindString(x.Expr)
				if name != "geode_prices_age_seconds" && !strings.Contains(metrics, "\n"+name+"{") {
					t.Errorf("%s, %s: no metric %s", file, title, name)
				}
				continue
			}
			sql := filled.Replace(timeFilter.ReplaceAllString(x.RawSQL, "$1 > now() - interval '90 days'"))
			// A single number that is NULL shows as "No data" too.
			var rows, empty int
			err := conn.QueryRow(ctx, "SELECT count(*), count(*) FILTER (WHERE to_jsonb(x)::text ~ '^\\{\"\\w+\": null\\}$') FROM ("+
				sql+") x").Scan(&rows, &empty)
			if err != nil || rows == 0 || empty > 0 {
				t.Errorf("%s, %s: rows %d, empty %d, %v", file, title, rows, empty, err)
			}
		}
	}
}
