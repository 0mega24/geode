package api

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"strings"
	"time"

	"github.com/go-chi/chi/v5"

	"github.com/0mega24/geode/server/internal/login"
	"github.com/0mega24/geode/server/internal/party"
)

const (
	loginsAMinute = 60
	mostSaid      = 16 << 10 // bytes; 32 members and 20 facts have about 4 KB
	slowest       = 10 * time.Second
)

// together is for players who signed in. Their token opens nothing of the owner, and the owner's nothing here.
func (a *API) together(r chi.Router) {
	r.Group(func(r chi.Router) {
		r.Use(limit(loginsAMinute))
		r.Post("/v1/login", func(w http.ResponseWriter, _ *http.Request) {
			write(w, map[string]string{"word": a.Login.Word()})
		})
		r.Post("/v1/login/check", a.signIn)
	})
	r.Delete("/v1/login", a.player(func(w http.ResponseWriter, r *http.Request, id string) {
		if err := a.Login.SignOut(r.Context(), id); err != nil {
			fail(w, r, err)
			return
		}
		w.WriteHeader(http.StatusNoContent)
	}))
	r.Post("/v1/party", a.player(a.say))
	r.Get("/v1/party", a.player(a.listen))
}

func (a *API) signIn(w http.ResponseWriter, r *http.Request) {
	r.Body = http.MaxBytesReader(w, r.Body, mostSaid)
	var c login.Check
	if !read(w, r, &c) {
		return
	}
	token, err := a.Login.SignIn(r.Context(), c)
	switch {
	case errors.Is(err, login.ErrNo):
		http.Error(w, login.ErrNo.Error(), http.StatusUnauthorized)
	case errors.Is(err, login.ErrSilent):
		http.Error(w, login.ErrSilent.Error(), http.StatusServiceUnavailable)
	case err != nil:
		fail(w, r, err)
	default:
		write(w, token)
	}
}

func bearer(r *http.Request) string {
	token, _ := strings.CutPrefix(r.Header.Get("Authorization"), "Bearer ")
	return token
}

func (a *API) player(next func(http.ResponseWriter, *http.Request, string)) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		id, err := a.Login.Account(r.Context(), bearer(r))
		if errors.Is(err, login.ErrNo) {
			http.Error(w, err.Error(), http.StatusUnauthorized)
			return
		}
		if err != nil {
			fail(w, r, err)
			return
		}
		next(w, r, id)
	}
}

func (a *API) say(w http.ResponseWriter, r *http.Request, id string) {
	r.Body = http.MaxBytesReader(w, r.Body, mostSaid)
	var s party.Say
	if !read(w, r, &s) {
		return
	}
	switch err := a.Party.Say(id, s); {
	case errors.Is(err, party.ErrFast):
		w.Header().Set("Retry-After", "1")
		http.Error(w, err.Error(), http.StatusTooManyRequests)
	case err != nil:
		http.Error(w, err.Error(), http.StatusUnprocessableEntity)
	default:
		w.WriteHeader(http.StatusNoContent)
	}
}

// listen is one long answer of server-sent events. The limits of the server for a whole answer do not fit it, so each
// write has its own.
func (a *API) listen(w http.ResponseWriter, r *http.Request, id string) {
	control := http.NewResponseController(w)
	send := func(line string) error {
		if err := control.SetWriteDeadline(time.Now().Add(slowest)); err != nil {
			return err
		}
		if _, err := fmt.Fprint(w, line, "\n\n"); err != nil {
			return err
		}
		return control.Flush()
	}
	if err := control.SetReadDeadline(time.Time{}); err != nil {
		fail(w, r, err)
		return
	}
	w.Header().Set("Content-Type", "text/event-stream")
	w.Header().Set("Cache-Control", "no-store")
	if send(": hello") != nil {
		return
	}
	token := bearer(r)
	ctx, stop := context.WithCancel(r.Context())
	defer stop()
	defer context.AfterFunc(a.Closing, stop)() //nolint:contextcheck // the end of the server ends each long answer
	_ = a.Party.Listen(ctx, id, func(told party.Told) error {
		text, err := json.Marshal(told)
		if err != nil {
			return err
		}
		return send("data: " + string(text))
	}, func() error {
		// A token can be taken back while its player listens.
		if _, err := a.Login.Account(ctx, token); err != nil {
			return err
		}
		return send(": still here")
	})
}
