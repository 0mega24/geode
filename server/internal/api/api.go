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
	"sync"
	"time"

	"github.com/go-chi/chi/v5"
	"github.com/go-chi/chi/v5/middleware"
	"github.com/jackc/pgx/v5/pgconn"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/0mega24/geode/server/internal/ingest"
	"github.com/0mega24/geode/server/internal/login"
	"github.com/0mega24/geode/server/internal/message"
	"github.com/0mega24/geode/server/internal/party"
	"github.com/0mega24/geode/server/internal/prices"
	"github.com/0mega24/geode/server/internal/profile"
	"github.com/0mega24/geode/server/internal/q"
	"github.com/0mega24/geode/server/internal/shared"
)

// mostBody is one batch: a full stock is the largest event, some hundred KB.
const mostBody = 4 << 20

const (
	atOnce    = 8   // requests of the owner that run at the same time
	perMinute = 600 // requests of the owner; the mod sends some twenty a round when it catches up
)

type API struct {
	Pool    *pgxpool.Pool
	DB      *q.Queries
	Prices  *prices.Service
	Profile *profile.Puller // nil without a key
	Token   string
	Web     fs.FS

	Login   *login.Service // nil without a list of players
	Party   *party.Rooms
	Shared  *shared.Service
	Closing context.Context // ends the long answers when the server stops
}

func (a *API) Handler() http.Handler {
	r := chi.NewRouter()
	r.Use(middleware.Recoverer, headers)
	r.Get("/healthz", a.health)
	r.Group(func(r chi.Router) {
		// The limits come behind the token, so a stranger cannot use them up.
		r.Use(a.onlyOwner, limit(perMinute), middleware.ThrottleBacklog(atOnce, 4*atOnce, 10*time.Second))
		r.Get("/metrics", a.metrics)
		r.Post("/v1/events", a.events)
		r.Get("/v1/prices", a.prices)
		r.Get("/v1/prices/{item}/history", a.history)
		r.Get("/v1/goals", list(a.DB.Goals))
		r.Get("/v1/stock", list(a.DB.Stock))
		r.Get("/v1/days", list(a.DB.Days))
		r.Get("/v1/progress", list(a.DB.Progress))
		r.Get("/v1/patterns", list(a.DB.Patterns))
		r.Get("/v1/suggestions", list(a.DB.Suggestions))
		r.Post("/v1/suggestions", a.suggest)
		r.Post("/v1/suggestions/{id}/{answer}", a.answer)
	})
	if a.Login != nil {
		a.together(r)
		a.sharedGoals(r)
	}
	// The page itself holds no data; it asks for the token.
	r.Handle("/*", http.FileServerFS(a.Web))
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
func (a *API) onlyOwner(next http.Handler) http.Handler {
	want := sha256.Sum256([]byte(a.Token))
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		token, ok := strings.CutPrefix(r.Header.Get("Authorization"), "Bearer ")
		got := sha256.Sum256([]byte(token))
		if a.Token == "" || !ok || subtle.ConstantTimeCompare(got[:], want[:]) != 1 {
			http.Error(w, "wrong token", http.StatusUnauthorized)
			return
		}
		next.ServeHTTP(w, r)
	})
}

// limit counts in fixed minutes. The mod takes 429 as "later" and keeps its events.
func limit(most int) func(http.Handler) http.Handler {
	var lock sync.Mutex
	var minute int64
	count := 0
	return func(next http.Handler) http.Handler {
		return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			lock.Lock()
			if now := time.Now().Unix() / 60; now != minute {
				minute, count = now, 0
			}
			count++
			over := count > most
			lock.Unlock()
			if over {
				w.Header().Set("Retry-After", "60")
				http.Error(w, "too many requests", http.StatusTooManyRequests)
				return
			}
			next.ServeHTTP(w, r)
		})
	}
}

func (a *API) health(w http.ResponseWriter, r *http.Request) {
	ctx, cancel := context.WithTimeout(r.Context(), 2*time.Second)
	defer cancel()
	if err := a.Pool.Ping(ctx); err != nil {
		http.Error(w, "no database", http.StatusServiceUnavailable)
		return
	}
	_, _ = w.Write([]byte("ok\n"))
}

func (a *API) events(w http.ResponseWriter, r *http.Request) {
	var b message.Batch
	if !read(w, r, &b) {
		return
	}
	now := time.Now()
	if err := b.Check(now); err != nil {
		http.Error(w, err.Error(), http.StatusUnprocessableEntity)
		return
	}
	fresh, err := ingest.Save(r.Context(), a.Pool, b.Events)
	if err != nil {
		fail(w, r, err)
		return
	}
	if a.Profile != nil {
		a.Profile.Saw(b.Events, now)
	}
	// The mod takes goals only for the profile it plays now, so the answer names whose they are.
	of := b.Events[len(b.Events)-1].Profile
	goals, err := a.DB.Accepted(r.Context(), of)
	if err != nil {
		fail(w, r, err)
		return
	}
	write(w, map[string]any{"new": fresh, "profile": of, "goals": goals})
}

func (a *API) prices(w http.ResponseWriter, r *http.Request) {
	l := a.Prices.List()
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

func (a *API) history(w http.ResponseWriter, r *http.Request) {
	days, err := strconv.ParseInt(r.URL.Query().Get("days"), 10, 32)
	if err != nil || days < 1 || days > 180 {
		days = 7
	}
	rows, err := a.DB.PriceHistory(r.Context(), q.PriceHistoryParams{Item: chi.URLParam(r, "item"), Days: int32(days)})
	if err != nil {
		fail(w, r, err)
		return
	}
	write(w, rows)
}

func (a *API) suggest(w http.ResponseWriter, r *http.Request) {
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
	id, err := a.DB.Suggest(r.Context(), q.SuggestParams{
		Profile: s.Profile, Item: s.Item, Amount: s.Amount, Reason: s.Reason,
	})
	if err != nil {
		fail(w, r, err)
		return
	}
	write(w, map[string]int64{"id": id})
}

var answers = map[string]string{"accept": "accepted", "refuse": "refused"}

func (a *API) answer(w http.ResponseWriter, r *http.Request) {
	id, err := strconv.ParseInt(chi.URLParam(r, "id"), 10, 64)
	state := answers[chi.URLParam(r, "answer")]
	if err != nil || state == "" {
		http.NotFound(w, r)
		return
	}
	rows, err := a.DB.Answer(r.Context(), q.AnswerParams{ID: id, State: state})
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
