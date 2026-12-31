package api

import (
	"errors"
	"fmt"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"testing/fstest"

	"github.com/jackc/pgx/v5/pgconn"
)

const token = "test-test-test-test-test-test-xx"

// ask uses no database: every case here must end before one is needed.
func ask(h http.Handler, method, path, auth, body string) int {
	r := httptest.NewRequest(method, path, strings.NewReader(body))
	if auth != "" {
		r.Header.Set("Authorization", auth)
	}
	w := httptest.NewRecorder()
	h.ServeHTTP(w, r)
	return w.Code
}

func TestOnlyOwner(t *testing.T) {
	h := (&API{Token: token, Web: fstest.MapFS{}}).Handler()
	for _, route := range []string{
		"GET /metrics", "POST /v1/events", "GET /v1/prices", "GET /v1/prices/LEATHER/history", "GET /v1/goals",
		"GET /v1/stock", "GET /v1/days", "GET /v1/progress", "GET /v1/patterns", "GET /v1/suggestions",
		"POST /v1/suggestions", "POST /v1/suggestions/1/accept",
	} {
		method, path, _ := strings.Cut(route, " ")
		for _, auth := range []string{"", "Bearer ", "Bearer wrong", token, "Bearer " + token + "x"} {
			if got := ask(h, method, path, auth, "{}"); got != http.StatusUnauthorized {
				t.Errorf("%s with %q: %d", route, auth, got)
			}
		}
	}
	closed := (&API{Web: fstest.MapFS{}}).Handler()
	if got := ask(closed, "GET", "/v1/goals", "Bearer ", ""); got != http.StatusUnauthorized {
		t.Errorf("no token set: %d", got)
	}
}

func TestIngestLimits(t *testing.T) {
	h := (&API{Token: token, Web: fstest.MapFS{}}).Handler()
	for name, c := range map[string]struct {
		body string
		want int
	}{
		"no json":     {"x", http.StatusBadRequest},
		"too large":   {`{"schema":1,"x":"` + strings.Repeat("a", mostBody) + `"}`, http.StatusRequestEntityTooLarge},
		"no events":   {`{"schema":1,"events":[]}`, http.StatusUnprocessableEntity},
		"many events": {`{"schema":1,"events":[{}` + strings.Repeat(",{}", 500) + `]}`, http.StatusUnprocessableEntity},
	} {
		if got := ask(h, "POST", "/v1/events", "Bearer "+token, c.body); got != c.want {
			t.Errorf("%s: %d, want %d", name, got, c.want)
		}
	}
}

func TestLimit(t *testing.T) {
	h := limit(2)(http.HandlerFunc(func(http.ResponseWriter, *http.Request) {}))
	last := 0
	// Five, because a new minute may begin in between.
	for range 5 {
		last = ask(h, "GET", "/", "", "")
	}
	if last != http.StatusTooManyRequests {
		t.Fatal(last)
	}
}

func TestRefused(t *testing.T) {
	for code, want := range map[string]bool{"22P05": true, "54000": true, "53100": false, "57P01": false} {
		if got := refused(fmt.Errorf("gain: %w", &pgconn.PgError{Code: code})); got != want {
			t.Errorf("%s: %v", code, got)
		}
	}
	if refused(errors.New("no connection")) {
		t.Error("a lost connection is no refusal")
	}
}
