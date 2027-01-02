package api

import (
	"errors"
	"fmt"
	"net"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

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
	h := (&Home{Token: token}).Handler()
	for _, route := range []string{
		"GET /metrics", "POST /v1/events", "GET /v1/prices", "GET /v1/goals",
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
	closed := (&Home{}).Handler()
	if got := ask(closed, "GET", "/v1/goals", "Bearer ", ""); got != http.StatusUnauthorized {
		t.Errorf("no token set: %d", got)
	}
}

func TestIngestLimits(t *testing.T) {
	h := (&Home{Token: token}).Handler()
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

// One address at its limit stops nobody else, and nobody can say that they are somebody else. 198.51.100.1 is a proxy.
func TestLimitForEachAddress(t *testing.T) {
	const most = 3
	for name, c := range map[string]struct {
		first, second string // the peer, then what it says for whom it asks
		proxies       []string
		who           func(*http.Request) string // home, when it is nil
		same          bool
	}{
		"two homes of one site":          {first: "2001:db8::1", second: "2001:db8:0:1::1", who: site, same: true},
		"two sites":                      {first: "2001:db8::1", second: "2001:db8:1::1", who: site},
		"two players":                    {first: "192.0.2.1", second: "192.0.2.2"},
		"one player":                     {first: "192.0.2.1", second: "192.0.2.1", same: true},
		"two of one home, with IPv6":     {first: "2001:db8::1", second: "2001:db8::2", same: true},
		"two homes, with IPv6":           {first: "2001:db8::1", second: "2001:db8:0:1::1"},
		"a player lies, no proxy":        {first: "192.0.2.1 203.0.113.1", second: "192.0.2.1 203.0.113.2", same: true},
		"two players behind the proxy":   {first: "198.51.100.1 192.0.2.1", second: "198.51.100.1 192.0.2.2", proxies: []string{"198.51.100.0/24"}},
		"a player lies to the proxy":     {first: "198.51.100.1 203.0.113.1, 192.0.2.1", second: "198.51.100.1 203.0.113.2, 192.0.2.1", proxies: []string{"198.51.100.0/24"}, same: true},
		"a player beside the proxy lies": {first: "192.0.2.1 203.0.113.1", second: "192.0.2.1 203.0.113.2", proxies: []string{"198.51.100.0/24"}, same: true},
	} {
		p := &Players{Proxies: c.proxies}
		who := home
		if c.who != nil {
			who = c.who
		}
		h := p.caller()(perMinute(most, who)(http.HandlerFunc(func(http.ResponseWriter, *http.Request) {})))
		from := func(who string) int {
			peer, says, _ := strings.Cut(who, " ")
			r := httptest.NewRequest(http.MethodGet, "/", nil)
			r.RemoteAddr = net.JoinHostPort(peer, "1")
			r.Header.Set("X-Forwarded-For", says)
			w := httptest.NewRecorder()
			h.ServeHTTP(w, r)
			return w.Code
		}
		for range most {
			from(c.first)
		}
		if got := from(c.second) == http.StatusTooManyRequests; got != c.same {
			t.Errorf("%s: stopped %v, want %v", name, got, c.same)
		}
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
