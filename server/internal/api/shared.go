package api

import (
	"errors"
	"net/http"

	"github.com/go-chi/chi/v5"

	"github.com/0mega24/geode/server/internal/limit"
	"github.com/0mega24/geode/server/internal/shared"
)

const (
	mostShared      = 1 << 20 // bytes; 500 chests with some items each have about 100 KB
	sharedPerMinute = 120     // requests of one player; the mod sends one for each of their goals a minute
)

// sharedGoals is for players who signed in, as the party is. Who is not in a goal gets a 404, as if it were not there.
func (p *Players) sharedGoals(r chi.Router) {
	most := eachPlayer(sharedPerMinute)
	r.Get("/v1/shared", p.player(most(func(w http.ResponseWriter, r *http.Request, me string) {
		goals, err := p.Shared.List(r.Context(), me)
		answerShared(w, r, map[string]any{"goals": goals}, err)
	})))
	r.Put("/v1/shared/{id}", p.player(most(func(w http.ResponseWriter, r *http.Request, me string) {
		var g shared.Goal
		if readShared(w, r, &g) {
			goal, err := p.Shared.Put(r.Context(), chi.URLParam(r, "id"), me, g)
			answerShared(w, r, goal, err)
		}
	})))
	r.Delete("/v1/shared/{id}", p.player(most(func(w http.ResponseWriter, r *http.Request, me string) {
		answerShared(w, r, nil, p.Shared.End(r.Context(), chi.URLParam(r, "id"), me))
	})))
	r.Put("/v1/shared/{id}/me", p.player(most(func(w http.ResponseWriter, r *http.Request, me string) {
		goal, err := p.Shared.Join(r.Context(), chi.URLParam(r, "id"), me)
		answerShared(w, r, goal, err)
	})))
	r.Post("/v1/shared/{id}/me", p.player(most(func(w http.ResponseWriter, r *http.Request, me string) {
		var report shared.Report
		if readShared(w, r, &report) {
			goal, err := p.Shared.Report(r.Context(), chi.URLParam(r, "id"), me, report)
			answerShared(w, r, goal, err)
		}
	})))
	r.Delete("/v1/shared/{id}/me", p.player(most(func(w http.ResponseWriter, r *http.Request, me string) {
		forget := r.URL.Query().Get("forget") == "true"
		answerShared(w, r, nil, p.Shared.Leave(r.Context(), chi.URLParam(r, "id"), me, forget))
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

// eachPlayer is a limit for each of them, so one who asks too often stops nobody else.
func eachPlayer(most int) func(playerHandler) playerHandler {
	count := limit.New(most)
	return func(next playerHandler) playerHandler {
		return func(w http.ResponseWriter, r *http.Request, id string) {
			if count.Over(id) {
				tooMany(w)
				return
			}
			next(w, r, id)
		}
	}
}
