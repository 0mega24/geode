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
	pool := pgtest.New(t)
	db := q.New(pool)
	return (&API{Pool: pool, DB: db, Prices: prices.New(db), Token: token, Web: fstest.MapFS{}}).Handler()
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
