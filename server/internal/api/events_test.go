package api

import (
	"bytes"
	"encoding/json"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"os"
	"strings"
	"testing"
	"testing/fstest"

	"github.com/0mega24/geode/server/internal/pgtest"
	"github.com/0mega24/geode/server/internal/prices"
	"github.com/0mega24/geode/server/internal/q"
)

// Every good sample goes in once, however often it is sent, and what the server does not know is not kept.
func TestSamplesInTheDatabase(t *testing.T) {
	text, err := os.ReadFile("../../schema/events.sample.json")
	if err != nil {
		t.Fatal(err)
	}
	var samples struct {
		Event struct{ Good, Personal map[string]json.RawMessage }
	}
	if err := json.Unmarshal(text, &samples); err != nil {
		t.Fatal(err)
	}
	pool := pgtest.New(t)
	db := q.New(pool)
	h := (&API{Pool: pool, DB: db, Prices: prices.New(db), Token: token, Web: fstest.MapFS{}}).Handler()
	var events []string
	for _, one := range samples.Event.Good {
		events = append(events, string(one))
	}
	batch := `{"schema":1,"events":[` + strings.Join(events, ",") + `]}`
	for _, want := range []int{len(events), 0} {
		var got struct{ New int }
		call(t, h, "POST", "/v1/events", batch, &got)
		if got.New != want {
			t.Fatalf("new = %d, want %d", got.New, want)
		}
	}
	for name, one := range samples.Event.Personal {
		if got := ask(h, "POST", "/v1/events", "Bearer "+token, `{"schema":1,"events":[`+string(one)+`]}`); got != http.StatusUnprocessableEntity {
			t.Errorf("%s: %d", name, got)
		}
	}
	for what, want := range map[string]int{
		"SELECT count(*) FROM events":                                                     len(events),
		"SELECT count(*) FROM events WHERE data ? 'weather'":                              0,
		"SELECT count(*) FROM events WHERE kind = 'weather' AND data = '{\"rain\":true}'": 1,
		"SELECT count(*) FROM events WHERE data::text LIKE '%Anna%'":                      0,
		"SELECT count(*) FROM v_state WHERE purse IS NULL":                                1,
		"SELECT sum(amount)::integer FROM gains WHERE name = 'Leather'":                   768,
	} {
		var got int
		if err := pool.QueryRow(t.Context(), what).Scan(&got); err != nil || got != want {
			t.Errorf("%s: %d, want %d, %v", what, got, want, err)
		}
	}
}

// All ways a request can end: taken, refused, a wrong token, a token at the wrong place, no database.
func TestTheTokenIsInNoLog(t *testing.T) {
	var log bytes.Buffer
	before := slog.Default()
	slog.SetDefault(slog.New(slog.NewTextHandler(&log, &slog.HandlerOptions{Level: slog.LevelDebug})))
	t.Cleanup(func() { slog.SetDefault(before) })
	pool := pgtest.New(t)
	db := q.New(pool)
	h := (&API{Pool: pool, DB: db, Prices: prices.New(db), Token: token, Web: fstest.MapFS{}}).Handler()
	good := batch()
	send := func(path, auth, body string) string {
		r := httptest.NewRequest(http.MethodPost, path, strings.NewReader(body))
		r.Header.Set("Authorization", auth)
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		return w.Body.String()
	}
	answers := send("/v1/events", "Bearer "+token, good) +
		send("/v1/events", "Bearer "+token, `{"schema":2}`) +
		send("/v1/events", "Bearer "+token+"x", good) +
		send("/v1/events?token="+token, "", good)
	pool.Close()
	answers += send("/v1/events", "Bearer "+token, strings.Replace(good, "000001", "000003", 1))
	if !strings.Contains(log.String(), "request failed") {
		t.Fatal("the lost database is not in the log:", log.String())
	}
	if strings.Contains(log.String()+answers, token) {
		t.Fatal(log.String(), answers)
	}
}
