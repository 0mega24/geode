// Package api answers the mod, the web page and Prometheus.
package api

import (
	"context"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/json"
	"errors"
	"io/fs"
	"log/slog"
	"net/http"
	"slices"
	"strconv"
	"strings"
	"time"

	"github.com/go-chi/chi/v5"
	"github.com/go-chi/chi/v5/middleware"
	"github.com/jackc/pgx/v5/pgconn"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/0mega24/geode/server/internal/ingest"
	"github.com/0mega24/geode/server/internal/limit"
	"github.com/0mega24/geode/server/internal/message"
	"github.com/0mega24/geode/server/internal/prices"
	"github.com/0mega24/geode/server/internal/profile"
	"github.com/0mega24/geode/server/internal/q"
)

// mostBody is one batch: a full stock is the largest event, some hundred KB.
const mostBody = 4 << 20

const (
	atOnce       = 8   // requests of the owner that run at the same time
	ownerAMinute = 600 // requests of the owner; the mod sends some twenty a round when it catches up
)

// Home is what the owner's mod, page and charts ask, on an address of the home network.
type Home struct {
	Pool   *pgxpool.Pool
	Prices *prices.Board
	Token  string
	Web    fs.FS
	// Words go to the jobs. One that waits already is enough, so nobody waits for the jobs.
	Words chan<- string
}

func (h *Home) Handler() http.Handler {
	db := q.New(h.Pool)
	r := chi.NewRouter()
	r.Use(middleware.Recoverer, headers)
	r.Get("/healthz", health(h.Pool))
	r.Group(func(r chi.Router) {
		// The limits come behind the token, so a stranger cannot use them up.
		r.Use(h.onlyOwner, perMinute(ownerAMinute, everyone), middleware.ThrottleBacklog(atOnce, 4*atOnce, 10*time.Second))
		r.Get("/metrics", h.metrics)
		r.Post("/v1/events", h.events)
		r.Get("/v1/prices", h.prices)
		r.Get("/v1/goals", list(db.Goals))
		r.Get("/v1/stock", list(db.Stock))
		r.Get("/v1/days", list(db.Days))
		r.Get("/v1/progress", list(db.Progress))
		r.Get("/v1/patterns", list(db.Patterns))
		r.Get("/v1/suggestions", list(db.Suggestions))
		r.Post("/v1/suggestions", h.suggest)
		r.Post("/v1/suggestions/{id}/{answer}", h.answer)
	})
	// The page itself holds no data; it asks for the token.
	r.Handle("/*", http.FileServerFS(h.Web))
	return r
}

func headers(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		h := w.Header()
		h.Set("Content-Security-Policy", "default-src 'self'; frame-ancestors 'none'")
		h.Set("X-Content-Type-Options", "nosniff")
		h.Set("Referrer-Policy", "no-referrer")
		next.ServeHTTP(w, r)
	})
}

// onlyOwner wants the token in a header. There is no cookie, so another web site cannot act as the owner.
func (h *Home) onlyOwner(next http.Handler) http.Handler {
	want := sha256.Sum256([]byte(h.Token))
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		token, ok := strings.CutPrefix(r.Header.Get("Authorization"), "Bearer ")
		got := sha256.Sum256([]byte(token))
		if h.Token == "" || !ok || subtle.ConstantTimeCompare(got[:], want[:]) != 1 {
			http.Error(w, "wrong token", http.StatusUnauthorized)
			return
		}
		next.ServeHTTP(w, r)
	})
}

// perMinute is a limit for each name that who finds. The mod takes 429 as "later" and keeps its events.
func perMinute(most int, who func(*http.Request) string) func(http.Handler) http.Handler {
	count := limit.New(most)
	return func(next http.Handler) http.Handler {
		return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			if count.Over(who(r)) {
				tooMany(w)
				return
			}
			next.ServeHTTP(w, r)
		})
	}
}

func everyone(*http.Request) string { return "" }

func tooMany(w http.ResponseWriter) {
	w.Header().Set("Retry-After", "60")
	http.Error(w, "too many requests", http.StatusTooManyRequests)
}

func health(pool *pgxpool.Pool) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		ctx, cancel := context.WithTimeout(r.Context(), 2*time.Second)
		defer cancel()
		if err := pool.Ping(ctx); err != nil {
			http.Error(w, "no database", http.StatusServiceUnavailable)
			return
		}
		_, _ = w.Write([]byte("ok\n"))
	}
}

func (h *Home) events(w http.ResponseWriter, r *http.Request) {
	var b message.Batch
	if !read(w, r, &b) {
		return
	}
	now := time.Now()
	if err := b.Check(now); err != nil {
		http.Error(w, err.Error(), http.StatusUnprocessableEntity)
		return
	}
	fresh, err := ingest.Save(r.Context(), h.Pool, b.Events)
	if err != nil {
		fail(w, r, err)
		return
	}
	if word := profile.Word(b.Events, now); word != "" {
		select {
		case h.Words <- word:
		default:
		}
	}
	// The mod takes goals only for the profile it plays now, so the answer names whose they are.
	of := b.Events[len(b.Events)-1].Profile
	goals, err := q.New(h.Pool).Accepted(r.Context(), of)
	if err != nil {
		fail(w, r, err)
		return
	}
	write(w, map[string]any{"new": fresh, "profile": of, "goals": goals})
}

func (h *Home) prices(w http.ResponseWriter, r *http.Request) {
	l := h.Prices.List()
	if l == nil {
		http.Error(w, "no prices yet", http.StatusServiceUnavailable)
		return
	}
	w.Header().Set("ETag", l.Tag)
	if r.Header.Get("If-None-Match") == l.Tag {
		w.WriteHeader(http.StatusNotModified)
		return
	}
	w.Header().Set("Content-Type", "application/json")
	_, _ = w.Write(l.Body)
}

func (h *Home) suggest(w http.ResponseWriter, r *http.Request) {
	var s struct {
		Profile string `json:"profile"`
		Item    string `json:"item"`
		Amount  int64  `json:"amount"`
		Reason  string `json:"reason"`
	}
	if !read(w, r, &s) {
		return
	}
	if len(s.Profile) > 40 || len(s.Item) > 200 || len(s.Reason) > 1000 {
		http.Error(w, "a text is too long", http.StatusUnprocessableEntity)
		return
	}
	if s.Profile == "" || s.Item == "" || s.Reason == "" || s.Amount < 1 {
		http.Error(w, "needs profile, item, amount and reason", http.StatusUnprocessableEntity)
		return
	}
	id, err := q.New(h.Pool).Suggest(r.Context(), q.SuggestParams{
		Profile: s.Profile, Item: s.Item, Amount: s.Amount, Reason: s.Reason,
	})
	if err != nil {
		fail(w, r, err)
		return
	}
	write(w, map[string]int64{"id": id})
}

var answers = map[string]string{"accept": "accepted", "refuse": "refused"}

func (h *Home) answer(w http.ResponseWriter, r *http.Request) {
	id, err := strconv.ParseInt(chi.URLParam(r, "id"), 10, 64)
	state := answers[chi.URLParam(r, "answer")]
	if err != nil || state == "" {
		http.NotFound(w, r)
		return
	}
	rows, err := q.New(h.Pool).Answer(r.Context(), q.AnswerParams{ID: id, State: state})
	if err != nil {
		fail(w, r, err)
		return
	}
	if rows == 0 {
		http.Error(w, "it has an answer already", http.StatusConflict)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}

func list[T any](ask func(context.Context) ([]T, error)) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		rows, err := ask(r.Context())
		if err != nil {
			fail(w, r, err)
			return
		}
		write(w, rows)
	}
}

func read(w http.ResponseWriter, r *http.Request, out any) bool {
	err := json.NewDecoder(http.MaxBytesReader(w, r.Body, mostBody)).Decode(out)
	if err == nil {
		return true
	}
	status := http.StatusBadRequest
	if _, large := errors.AsType[*http.MaxBytesError](err); large {
		status = http.StatusRequestEntityTooLarge
	}
	http.Error(w, err.Error(), status)
	return false
}

func write(w http.ResponseWriter, value any) {
	w.Header().Set("Content-Type", "application/json")
	w.Header().Set("Cache-Control", "no-store")
	_ = json.NewEncoder(w).Encode(value)
}

// refused is true when Postgres will never take the data: a bad value, a broken rule or a limit of its own. With a 500
// the mod would send the same batch forever, and all behind it would wait.
func refused(err error) bool {
	var e *pgconn.PgError
	return errors.As(err, &e) && len(e.Code) == 5 && slices.Contains([]string{"22", "23", "54"}, e.Code[:2])
}

func fail(w http.ResponseWriter, r *http.Request, err error) {
	slog.Error("request failed", "path", r.URL.Path, "err", err)
	if refused(err) {
		http.Error(w, "the database can not hold this", http.StatusUnprocessableEntity)
		return
	}
	http.Error(w, "server error", http.StatusInternalServerError)
}
