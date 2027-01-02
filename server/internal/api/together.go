package api

import (
	"context"
	"errors"
	"net/http"
	"strings"
	"time"

	"github.com/go-chi/chi/v5"
	"github.com/go-chi/chi/v5/middleware"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/0mega24/geode/server/internal/bus"
	"github.com/0mega24/geode/server/internal/login"
	"github.com/0mega24/geode/server/internal/party"
	"github.com/0mega24/geode/server/internal/q"
	"github.com/0mega24/geode/server/internal/shared"
)

// LeaveWithin spreads the players who go over to the next version, so they do not all come at once.
const LeaveWithin = 5 * time.Second

const (
	loginsAMinute = 20       // requests of one address, and a sign-in needs two
	mostSaid      = 16 << 10 // bytes of a sign-in
)

// Players is what the games of players ask, on an address that is open to the internet. Their token opens nothing of the
// owner, and the owner's nothing here.
type Players struct {
	Pool    *pgxpool.Pool
	Proxies []string // whose word about the address of a caller counts
	Login   *login.Service
	Bus     *bus.Bus
	Party   *party.Rooms
	Shared  *shared.Service
	Closing context.Context // ends the lines when the server stops
	Moving  context.Context // ends them one by one, as the next version is there
}

func (p *Players) Handler() http.Handler {
	r := chi.NewRouter()
	r.Use(middleware.Recoverer, headers, p.caller())
	r.Get("/healthz", health(p.Pool))
	p.together(r)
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
	r.Get("/v1/bus", p.player(p.line))
	r.Get("/v1/me", p.player(func(w http.ResponseWriter, r *http.Request, id string) {
		own, err := p.Shared.Own(r.Context(), id)
		if err != nil {
			fail(w, r, err)
			return
		}
		write(w, own)
	}))
	r.Delete("/v1/me", p.player(p.forget))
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

// forget leaves nothing of the player. Their line ends first and none comes before it is done, as a message that is on its
// way could make a goal again.
func (p *Players) forget(w http.ResponseWriter, r *http.Request, id string) {
	release, err := p.Bus.Hold(r.Context(), id)
	if err != nil {
		fail(w, r, err)
		return
	}
	defer release()
	concerns, err := p.Shared.Forget(r.Context(), id, func(ctx context.Context, tx pgx.Tx) error {
		return q.New(tx).EndToken(ctx, id)
	})
	if err != nil {
		fail(w, r, err)
		return
	}
	p.changed(concerns)
	w.WriteHeader(http.StatusNoContent)
}

func bearer(r *http.Request) string {
	token, _ := strings.CutPrefix(r.Header.Get("Authorization"), "Bearer ")
	return token
}

func (p *Players) player(next func(http.ResponseWriter, *http.Request, string)) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		if id := p.who(w, r); id != "" {
			next(w, r, id)
		}
	}
}

// who is the account of the caller. It is empty when there is none, and then the caller has heard why.
func (p *Players) who(w http.ResponseWriter, r *http.Request) string {
	id, err := p.Login.Account(r.Context(), bearer(r))
	if errors.Is(err, login.ErrNo) {
		http.Error(w, err.Error(), http.StatusUnauthorized)
		return ""
	}
	if err != nil {
		fail(w, r, err)
		return ""
	}
	return id
}
