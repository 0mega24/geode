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
	"github.com/go-chi/chi/v5/middleware"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/0mega24/geode/server/internal/login"
	"github.com/0mega24/geode/server/internal/party"
	"github.com/0mega24/geode/server/internal/shared"
)

const (
	loginsAMinute = 20       // requests of one address, and a sign-in needs two
	mostSaid      = 16 << 10 // bytes; 32 members and 20 facts have about 4 KB
	slowest       = 10 * time.Second
)

// Players is what the games of players ask, on an address that is open to the internet. Their token opens nothing of the
// owner, and the owner's nothing here.
type Players struct {
	Pool    *pgxpool.Pool
	Proxies []string // whose word about the address of a caller counts
	Login   *login.Service
	Party   *party.Rooms
	Shared  *shared.Service
	Closing context.Context // ends the long answers when the server stops
}

func (p *Players) Handler() http.Handler {
	r := chi.NewRouter()
	r.Use(middleware.Recoverer, headers, p.caller())
	r.Get("/healthz", health(p.Pool))
	p.together(r)
	p.sharedGoals(r)
	return r
}

func (p *Players) caller() func(http.Handler) http.Handler {
	if len(p.Proxies) == 0 {
		return middleware.ClientIPFromRemoteAddr
	}
	return middleware.ClientIPFromXFF(p.Proxies...)
}

// home is the address of the caller. With IPv6 each home has a whole /64, so that counts as one.
func home(r *http.Request) string {
	ip := middleware.GetClientIPAddr(r.Context())
	if ip.Is6() {
		net, _ := ip.WithZone("").Prefix(64)
		return net.String()
	}
	return ip.String()
}

func (p *Players) together(r chi.Router) {
	r.Group(func(r chi.Router) {
		r.Use(perMinute(loginsAMinute, home))
		r.Post("/v1/login", func(w http.ResponseWriter, _ *http.Request) {
			write(w, map[string]string{"word": p.Login.Word()})
		})
		r.Post("/v1/login/check", p.signIn)
	})
	r.Delete("/v1/login", p.player(func(w http.ResponseWriter, r *http.Request, id string) {
		if err := p.Login.SignOut(r.Context(), id); err != nil {
			fail(w, r, err)
			return
		}
		w.WriteHeader(http.StatusNoContent)
	}))
	r.Post("/v1/party", p.player(p.say))
	r.Get("/v1/party", p.player(p.listen))
}

func (p *Players) signIn(w http.ResponseWriter, r *http.Request) {
	r.Body = http.MaxBytesReader(w, r.Body, mostSaid)
	var c login.Check
	if !read(w, r, &c) {
		return
	}
	token, err := p.Login.SignIn(r.Context(), c)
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

func (p *Players) player(next func(http.ResponseWriter, *http.Request, string)) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		id, err := p.Login.Account(r.Context(), bearer(r))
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

func (p *Players) say(w http.ResponseWriter, r *http.Request, id string) {
	r.Body = http.MaxBytesReader(w, r.Body, mostSaid)
	var s party.Say
	if !read(w, r, &s) {
		return
	}
	switch err := p.Party.Say(id, s); {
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
func (p *Players) listen(w http.ResponseWriter, r *http.Request, id string) {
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
	defer context.AfterFunc(p.Closing, stop)() //nolint:contextcheck // the end of the server ends each long answer
	_ = p.Party.Listen(ctx, id, func(told party.Told) error {
		text, err := json.Marshal(told)
		if err != nil {
			return err
		}
		return send("data: " + string(text))
	}, func() error {
		// A token can be taken back while its player listens.
		if _, err := p.Login.Account(ctx, token); err != nil {
			return err
		}
		return send(": still here")
	})
}
