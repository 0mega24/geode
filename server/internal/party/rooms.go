package party

import (
	"errors"
	"maps"
	"slices"
	"sync"
	"time"
)

const (
	mostOfRun   = 2000 // facts of one player in one run
	forgotten   = time.Hour
	sweepsEvery = time.Minute
)

// ErrNowhere means that the game did not say where it is.
var ErrNowhere = errors.New("first say where you are")

// member is one player in one run. It stays when they leave, as what they took stays taken.
type member struct {
	names map[string]bool
	facts []Fact // each one that was news, in order, so a listener needs only to know how far they are
	best  map[Fact]int
	heard time.Time
}

// run is one server of Hypixel. Strangers can be in the same one; who hears whom is asked for each pair.
type run map[string]*member

// Rooms holds all runs. Nothing of it is written anywhere.
type Rooms struct {
	wake  func(id string) // there is news for this player
	lock  sync.Mutex
	runs  map[string]run
	where map[string]string // the server of each player
	swept time.Time
}

func New(wake func(id string)) *Rooms {
	return &Rooms{wake: wake, runs: map[string]run{}, where: map[string]string{}}
}

// Enter takes where a player is and whom they name.
func (r *Rooms) Enter(id string, h Here) error {
	if err := h.check(); err != nil {
		return err
	}
	r.lock.Lock()
	defer r.lock.Unlock()
	now := time.Now()
	r.sweep(now)
	if old := r.where[id]; old != h.Server {
		r.where[id] = h.Server
		r.leave(old)
	}
	m := r.member(id, h.Server)
	m.heard = now
	m.names = map[string]bool{}
	for _, name := range h.Party {
		m.names[name] = true
	}
	r.tell(id, m)
	return nil
}

// See takes what a player saw. Facts that the table does not know are left out: the mod may be newer than we are.
func (r *Rooms) See(id string, s Seen) error {
	if err := s.check(); err != nil {
		return err
	}
	r.lock.Lock()
	defer r.lock.Unlock()
	m := r.runs[r.where[id]][id]
	if m == nil {
		return ErrNowhere
	}
	m.heard = time.Now()
	for _, f := range s.Facts {
		m.add(f)
	}
	r.tell(id, m)
	return nil
}

// Hearers are the others of the party who hear this player now, and the server that all of them are on.
func (r *Rooms) Hearers(id string) (server string, others []string) {
	r.lock.Lock()
	defer r.lock.Unlock()
	server = r.where[id]
	all := r.runs[server]
	if all[id] == nil {
		return server, nil
	}
	return server, all.hearers(id)
}

// hearers name the player, and the player names them. Who is not named back is not told why they hear nothing.
func (all run) hearers(id string) []string {
	return slices.DeleteFunc(slices.Sorted(maps.Keys(all[id].names)), func(other string) bool {
		m := all[other]
		return m == nil || !m.names[id] || other == id
	})
}

func (r *Rooms) tell(id string, m *member) {
	r.wake(id)
	for name := range m.names {
		r.wake(name)
	}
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
		if r.where[id] == server {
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
	maps.DeleteFunc(r.where, func(id, server string) bool { return r.runs[server][id] == nil })
}

// Hearing is how far a line is with each of the others.
type Hearing struct {
	ID     string
	server string
	upTo   map[*member]int
}

// News has the listener's own facts only the first time: their game may have started anew and lost them.
func (r *Rooms) News(h *Hearing) []Told {
	r.lock.Lock()
	defer r.lock.Unlock()
	server := r.where[h.ID]
	all := r.runs[server]
	me := all[h.ID]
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
			out = append(out, Told{id, server, slices.Clone(m.facts[h.upTo[m]:])})
		}
		h.upTo[m] = len(m.facts)
	}
	if _, before := h.upTo[me]; before {
		h.upTo[me] = len(me.facts)
	} else {
		tell(h.ID, me)
	}
	for _, other := range all.hearers(h.ID) {
		tell(other, all[other])
	}
	return out
}
