package party

import (
	"context"
	"errors"
	"maps"
	"slices"
	"sync"
	"time"
)

const (
	perSecond   = 20.0 // facts of one player
	atOnce      = 40.0 // so that a message a little early is not refused
	mostOfRun   = 2000 // facts of one player in one run
	forgotten   = time.Hour
	keepalive   = 20 * time.Second
	sweepsEvery = time.Minute
	mostLines   = 2000 // players who listen at the same time
)

var (
	// ErrFast means later, with the same message.
	ErrFast = errors.New("too many facts, send them again later")
	// ErrFull means that nobody more can listen now.
	ErrFull = errors.New("the server is full, try again later")
	// ErrReplaced ends an answer when the same player listens anew.
	ErrReplaced = errors.New("this player listens somewhere else")
)

// member is one player in one run. It stays when they leave, as what they took stays taken.
type member struct {
	names map[string]bool
	facts []Fact // each one that was news, in order, so a listener needs only to know how far they are
	best  map[Fact]int
	heard time.Time
}

// run is one server of Hypixel. Strangers can be in the same one; who hears whom is asked for each pair.
type run map[string]*member

type player struct {
	server string
	budget float64
	since  time.Time
	wake   chan struct{} // nil while nobody listens
	stop   context.CancelCauseFunc
}

// Rooms holds all runs. Nothing of it is written anywhere.
type Rooms struct {
	lock    sync.Mutex
	runs    map[string]run
	players map[string]*player
	swept   time.Time
	lines   int
}

func New() *Rooms {
	return &Rooms{runs: map[string]run{}, players: map[string]*player{}}
}

func (r *Rooms) player(id string) *player {
	p := r.players[id]
	if p == nil {
		p = &player{budget: atOnce, since: time.Now()}
		r.players[id] = p
	}
	return p
}

// Say takes what a player saw. Facts that the table does not know are left out: the mod may be newer than we are.
func (r *Rooms) Say(id string, s Say) error {
	if err := s.check(); err != nil {
		return err
	}
	r.lock.Lock()
	defer r.lock.Unlock()
	now := time.Now()
	r.sweep(now)
	p := r.player(id)
	if !p.spend(max(1, len(s.Facts)), now) {
		return ErrFast
	}
	if p.server != s.Server {
		old := p.server
		p.server = s.Server
		r.leave(old)
	}
	m := r.member(id, s.Server)
	m.heard = now
	m.names = map[string]bool{}
	for _, name := range s.Party {
		m.names[name] = true
	}
	for _, f := range s.Facts {
		m.add(f)
	}
	r.wake(id)
	for name := range m.names {
		r.wake(name)
	}
	return nil
}

func (r *Rooms) member(id, server string) *member {
	if r.runs[server] == nil {
		r.runs[server] = run{}
	}
	m := r.runs[server][id]
	if m == nil {
		m = &member{best: map[Fact]int{}}
		r.runs[server][id] = m
	}
	return m
}

func (p *player) spend(facts int, now time.Time) bool {
	p.budget = min(atOnce, p.budget+perSecond*now.Sub(p.since).Seconds())
	p.since = now
	if p.budget < float64(facts) {
		return false
	}
	p.budget -= float64(facts)
	return true
}

func (m *member) add(f Fact) {
	id := f
	id.Value = 0
	if !f.known() || f.Value <= m.best[id] || len(m.facts) == mostOfRun {
		return
	}
	m.best[id] = f.Value
	m.facts = append(m.facts, f)
}

// leave forgets a run when the last one went to another server.
func (r *Rooms) leave(server string) {
	for id := range r.runs[server] {
		if p := r.players[id]; p != nil && p.server == server {
			return
		}
	}
	delete(r.runs, server)
}

func (r *Rooms) sweep(now time.Time) {
	if now.Sub(r.swept) < sweepsEvery {
		return
	}
	r.swept = now
	for server, all := range r.runs {
		maps.DeleteFunc(all, func(_ string, m *member) bool { return now.Sub(m.heard) >= forgotten })
		if len(all) == 0 {
			delete(r.runs, server)
		}
	}
	maps.DeleteFunc(r.players, func(id string, p *player) bool {
		return p.wake == nil && r.runs[p.server][id] == nil
	})
}

func (r *Rooms) wake(id string) {
	if p := r.players[id]; p != nil && p.wake != nil {
		select {
		case p.wake <- struct{}{}:
		default:
		}
	}
}

// Listen sends what the others of the party saw, all of it first and then what is new, until ctx ends. Now and then it
// calls alive, which can end it. Who names a player that does not name them back hears nothing, and is not told why.
func (r *Rooms) Listen(ctx context.Context, id string, send func(Told) error, alive func() error) error {
	ctx, stop := context.WithCancelCause(ctx)
	defer stop(nil)
	wake := make(chan struct{}, 1)
	r.lock.Lock()
	// One that ended before its turn came must not end the newer one.
	if ctx.Err() != nil {
		r.lock.Unlock()
		return context.Cause(ctx)
	}
	p := r.player(id)
	if p.stop == nil && r.lines == mostLines {
		r.lock.Unlock()
		return ErrFull
	}
	if p.stop != nil {
		p.stop(ErrReplaced)
	} else {
		r.lines++
	}
	p.wake, p.stop = wake, stop
	r.lock.Unlock()
	defer func() {
		r.lock.Lock()
		defer r.lock.Unlock()
		if p.wake == wake {
			p.wake, p.stop = nil, nil
			r.lines--
		}
	}()

	tick := time.NewTicker(keepalive)
	defer tick.Stop()
	h := hearing{id: id}
	for {
		for _, told := range r.news(&h) {
			if err := send(told); err != nil {
				return err
			}
		}
		select {
		case <-ctx.Done():
			return context.Cause(ctx)
		case <-wake:
		case <-tick.C:
			if err := alive(); err != nil {
				return err
			}
		}
	}
}

// hearing is how far a listener is with each of the others.
type hearing struct {
	id     string
	server string
	upTo   map[*member]int
}

// news has the listener's own facts only the first time: their game may have started anew and lost them.
func (r *Rooms) news(h *hearing) []Told {
	r.lock.Lock()
	defer r.lock.Unlock()
	server := r.player(h.id).server
	all := r.runs[server]
	me := all[h.id]
	if me == nil {
		return nil
	}
	if h.server != server {
		h.server, h.upTo = server, map[*member]int{}
	}
	me.heard = time.Now()
	var out []Told
	tell := func(id string, m *member) {
		if h.upTo[m] < len(m.facts) {
			out = append(out, Told{server, id, slices.Clone(m.facts[h.upTo[m]:])})
		}
		h.upTo[m] = len(m.facts)
	}
	if _, before := h.upTo[me]; before {
		h.upTo[me] = len(me.facts)
	} else {
		tell(h.id, me)
	}
	for _, other := range slices.Sorted(maps.Keys(me.names)) {
		if m := all[other]; m != nil && m.names[h.id] && other != h.id {
			tell(other, m)
		}
	}
	return out
}
