package api

import (
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"testing/fstest"
	"time"

	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/0mega24/geode/server/internal/pg"
	"github.com/0mega24/geode/server/internal/pgtest"
	"github.com/0mega24/geode/server/internal/prices"
	"github.com/0mega24/geode/server/internal/q"
)

func call(t *testing.T, h http.Handler, method, path, body string, out any) {
	t.Helper()
	r := httptest.NewRequest(method, path, strings.NewReader(body))
	r.Header.Set("Authorization", "Bearer "+token)
	w := httptest.NewRecorder()
	h.ServeHTTP(w, r)
	if w.Code != http.StatusOK {
		t.Fatalf("%s %s: %d %s", method, path, w.Code, w.Body)
	}
	if out != nil {
		if err := json.Unmarshal(w.Body.Bytes(), out); err != nil {
			t.Fatal(err, w.Body)
		}
	}
}

// batch is one made-up gain of the profile Apple.
func batch() string {
	return fmt.Sprintf(`{"schema":1,"events":[{"id":"00000000-0000-4000-8000-000000000001",
"session":"00000000-0000-4000-8000-000000000002","at":%d,"profile":"Apple","kind":"gain",
"data":{"what":"item","name":"Leather","item":"LEATHER","area":"Barn","count":3}}]}`, time.Now().UnixMilli())
}

func server(t *testing.T) http.Handler {
	t.Helper()
	return homeOf(pgtest.As(t, pgtest.New(t), pg.Owner)).Handler()
}

func homeOf(pool *pgxpool.Pool) *Home {
	return &Home{Pool: pool, Prices: prices.NewBoard(q.New(pool)), Token: token, Web: fstest.MapFS{}}
}

func TestSentTwiceCountsOnce(t *testing.T) {
	h := server(t)
	b := batch()
	for _, want := range []int{1, 0} {
		var got struct{ New int }
		call(t, h, "POST", "/v1/events", b, &got)
		if got.New != want {
			t.Fatalf("new = %d, want %d", got.New, want)
		}
	}
	var days []struct{ Profile string }
	call(t, h, "GET", "/v1/days", "", &days)
	call(t, h, "GET", "/v1/patterns", "", nil)
	call(t, h, "GET", "/metrics", "", nil)
	if len(days) != 1 || days[0].Profile != "Apple" {
		t.Fatal(days)
	}
}

func TestAnswerNamesItsProfile(t *testing.T) {
	var got struct{ Profile string }
	call(t, server(t), "POST", "/v1/events", batch(), &got)
	if got.Profile != "Apple" {
		t.Fatalf("profile = %q", got.Profile)
	}
}

// A session in the same place without the item counts as none of it.
func TestRatesCountSessionsWithout(t *testing.T) {
	h := server(t)
	now := time.Now().UnixMilli()
	n := 0
	var events []string
	event := func(session, kind, data string) {
		n++
		events = append(events, fmt.Sprintf(`{"id":"00000000-0000-4000-8000-%012d","session":"00000000-0000-4000-9000-%012s",
"at":%d,"profile":"Apple","kind":"%s","data":%s}`, n, session, now, kind, data))
	}
	for _, session := range []string{"1", "2", "3"} {
		for range 6 {
			event(session, "state", `{"area":"Barn"}`)
		}
	}
	event("1", "gain", `{"what":"item","name":"Leather","area":"Barn","count":60}`)
	call(t, h, "POST", "/v1/events", `{"schema":1,"events":[`+strings.Join(events, ",")+`]}`, nil)
	var got []struct {
		Sessions    int
		Median, Low float64
	}
	call(t, h, "GET", "/v1/patterns", "", &got)
	if len(got) != 1 || got[0].Sessions != 3 || got[0].Median != 0 || got[0].Low != 0 {
		t.Fatalf("%+v", got)
	}
}
