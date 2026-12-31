package api

import (
	"errors"
	"net/http"
	"sync"
	"time"

	"github.com/go-chi/chi/v5"

	"github.com/0mega24/geode/server/internal/shared"
)

const (
	mostShared      = 1 << 20 // bytes; 500 chests with some items each have about 100 KB
	sharedPerMinute = 120     // requests of one player; the mod sends one for each of their goals a minute
)

// sharedGoals is for players who signed in, as the party is. Who is not in a goal gets a 404, as if it were not there.
func (a *API) sharedGoals(r chi.Router) {
	most := eachPlayer(sharedPerMinute)
	r.Get("/v1/shared", a.player(most(func(w http.ResponseWriter, r *http.Request, me string) {
		goals, err := a.Shared.List(r.Context(), me)
		answerShared(w, r, map[string]any{"goals": goals}, err)
	})))
	r.Put("/v1/shared/{id}", a.player(most(func(w http.ResponseWriter, r *http.Request, me string) {
		var g shared.Goal
		if readShared(w, r, &g) {
			goal, err := a.Shared.Put(r.Context(), chi.URLParam(r, "id"), me, g)
			answerShared(w, r, goal, err)
		}
	})))
	r.Delete("/v1/shared/{id}", a.player(most(func(w http.ResponseWriter, r *http.Request, me string) {
		answerShared(w, r, nil, a.Shared.End(r.Context(), chi.URLParam(r, "id"), me))
	})))
	r.Put("/v1/shared/{id}/me", a.player(most(func(w http.ResponseWriter, r *http.Request, me string) {
		goal, err := a.Shared.Join(r.Context(), chi.URLParam(r, "id"), me)
		answerShared(w, r, goal, err)
	})))
	r.Post("/v1/shared/{id}/me", a.player(most(func(w http.ResponseWriter, r *http.Request, me string) {
		var report shared.Report
		if readShared(w, r, &report) {
			goal, err := a.Shared.Report(r.Context(), chi.URLParam(r, "id"), me, report)
			answerShared(w, r, goal, err)
		}
	})))
	r.Delete("/v1/shared/{id}/me", a.player(most(func(w http.ResponseWriter, r *http.Request, me string) {
		forget := r.URL.Query().Get("forget") == "true"
		answerShared(w, r, nil, a.Shared.Leave(r.Context(), chi.URLParam(r, "id"), me, forget))
	})))
}

func readShared(w http.ResponseWriter, r *http.Request, out any) bool {
	r.Body = http.MaxBytesReader(w, r.Body, mostShared)
	return read(w, r, out)
}

func answerShared(w http.ResponseWriter, r *http.Request, value any, err error) {
	var bad shared.BadError
	switch {
	case errors.Is(err, shared.ErrNo):
		http.Error(w, shared.ErrNo.Error(), http.StatusNotFound)
	case errors.Is(err, shared.ErrMany):
		http.Error(w, shared.ErrMany.Error(), http.StatusConflict)
	case errors.As(err, &bad):
		http.Error(w, bad.Error(), http.StatusUnprocessableEntity)
	case err != nil:
		fail(w, r, err)
	case value == nil:
		w.WriteHeader(http.StatusNoContent)
	default:
		write(w, value)
	}
}

type playerHandler = func(http.ResponseWriter, *http.Request, string)

// eachPlayer is limit for each of them, so one who asks too often stops nobody else.
func eachPlayer(most int) func(playerHandler) playerHandler {
	var lock sync.Mutex
	var minute int64
	count := map[string]int{}
	return func(next playerHandler) playerHandler {
		return func(w http.ResponseWriter, r *http.Request, id string) {
			lock.Lock()
			if now := time.Now().Unix() / 60; now != minute {
				minute = now
				clear(count)
			}
			count[id]++
			over := count[id] > most
			lock.Unlock()
			if over {
				w.Header().Set("Retry-After", "60")
				http.Error(w, "too many requests", http.StatusTooManyRequests)
				return
			}
			next(w, r, id)
		}
	}
}
