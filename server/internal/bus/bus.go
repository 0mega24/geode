// Package bus knows who has a line, and what is still to be told over it. Nothing in it waits for a game: what stays true
// is not queued but only marked as changed, and of what is heard by who is there now only the last few are kept.
package bus

import (
	"context"
	"encoding/json"
	"errors"
	"maps"
	"slices"
	"sync"
	"time"
)

const (
	// Version is the one of all messages.
	Version = 1

	toSayIt     = 2 * time.Second // the last word to a line, which ends by itself after it
	perSecond   = 20.0            // messages of one player, or facts in them
	atOnce      = 40.0
	mostLines   = 2000
	mostMoments = 32
	sweepsEvery = time.Minute
)

var (
	// ErrFull means that nobody more can have a line now.
	ErrFull = errors.New("the server is full, try again later")
	// ErrHeld means that all of this player is being deleted.
	ErrHeld = errors.New("the data of this player is being deleted")
	// ErrReplaced ends a line when the same player opens a new one.
	ErrReplaced = errors.New("this player has a newer line")
)

// Event is every message, in both ways. From and At are written here and never taken from a game.
type Event struct {
	V     int             `json:"v"`
	ID    string          `json:"id,omitempty"`
	Topic string          `json:"topic"`
	Kind  string          `json:"kind"`
	From  string          `json:"from,omitempty"`
	At    int64           `json:"at,omitempty"` // milliseconds since 1970
	Data  json.RawMessage `json:"data,omitempty"`
}

// Line is one player who hears.
type Line struct {
	Wake    chan struct{} // carries nothing: it says "look again"
	stop    context.CancelCauseFunc
	moments []Event
	changed map[string]bool
}

type player struct {
	line   *Line
	open   int           // also lines that end now
	ended  chan struct{} // closed when the last one has ended; somebody waits for it
	budget float64
	since  time.Time
}

type Bus struct {
	lock    sync.Mutex
	players map[string]*player
	lines   int
	swept   time.Time
}

func New() *Bus { return &Bus{players: map[string]*player{}} }

func (b *Bus) player(id string, now time.Time) *player {
	p := b.players[id]
	if p == nil {
		p = &player{budget: atOnce, since: now}
		b.players[id] = p
	}
	return p
}

// Open gives the player a line and ends the one before. Its context ends with the line; Close gives the place back.
func (b *Bus) Open(ctx context.Context, id string) (context.Context, *Line, error) {
	b.lock.Lock()
	defer b.lock.Unlock()
	now := time.Now()
	b.sweep(now)
	p := b.player(id, now)
	switch {
	case p.ended != nil:
		return nil, nil, ErrHeld
	case p.line != nil:
		p.line.stop(ErrReplaced)
	case b.lines == mostLines:
		return nil, nil, ErrFull
	default:
		b.lines++
	}
	p.open++
	ctx, stop := context.WithCancelCause(ctx)
	p.line = &Line{Wake: make(chan struct{}, 1), stop: stop, changed: map[string]bool{}}
	return ctx, p.line, nil
}

func (b *Bus) Close(id string, l *Line) {
	b.lock.Lock()
	defer b.lock.Unlock()
	l.stop(nil)
	p := b.players[id] // it is there as long as a line is open
	if p.line == l {
		p.line = nil
		b.lines--
	}
	if p.open--; p.open == 0 && p.ended != nil {
		close(p.ended)
	}
}

// Hold tells the line of a player the last there is, ends it and waits until nothing of it is being done any more. There is
// no new one before release.
func (b *Bus) Hold(ctx context.Context, id string, last Event) (release func(), err error) {
	b.lock.Lock()
	p := b.player(id, time.Now())
	if p.ended != nil {
		b.lock.Unlock()
		return nil, ErrHeld
	}
	ended := make(chan struct{})
	p.ended = ended
	if l := p.line; l != nil {
		time.AfterFunc(toSayIt, func() { l.stop(ErrHeld) })
	}
	if p.open == 0 {
		close(ended)
	}
	b.lock.Unlock()
	b.Tell(id, last)
	release = func() {
		b.lock.Lock()
		defer b.lock.Unlock()
		p.ended = nil
	}
	select {
	case <-ended:
		return release, nil
	case <-ctx.Done():
		release()
		return nil, ctx.Err()
	}
}

// sweep forgets who has no line, once they have been silent for so long that their budget is full again.
func (b *Bus) sweep(now time.Time) {
	if now.Sub(b.swept) < sweepsEvery {
		return
	}
	b.swept = now
	maps.DeleteFunc(b.players, func(_ string, p *player) bool {
		return p.open == 0 && p.ended == nil && now.Sub(p.since) >= sweepsEvery
	})
}

// Spend says how long the player has to wait before the next message is read. So who talks too much loses nothing and
// holds up only themselves.
func (b *Bus) Spend(id string, cost int) time.Duration {
	b.lock.Lock()
	defer b.lock.Unlock()
	now := time.Now()
	p := b.player(id, now)
	p.budget = min(atOnce, p.budget+perSecond*now.Sub(p.since).Seconds()) - float64(cost)
	p.since = now
	return time.Duration(max(0, -p.budget) / perSecond * float64(time.Second))
}

// Wake lets a line look for news of the party.
func (b *Bus) Wake(id string) { b.with(id, func(*Line) {}) }

// Changed marks a topic whose state the line has to read again.
func (b *Bus) Changed(id, topic string) { b.with(id, func(l *Line) { l.changed[topic] = true }) }

// Tell is for what is over soon. When too many of them wait the oldest goes.
func (b *Bus) Tell(id string, e Event) {
	b.with(id, func(l *Line) {
		if len(l.moments) == mostMoments {
			l.moments = slices.Delete(l.moments, 0, 1)
		}
		l.moments = append(l.moments, e)
	})
}

func (b *Bus) with(id string, do func(*Line)) {
	b.lock.Lock()
	defer b.lock.Unlock()
	p := b.players[id]
	if p == nil || p.line == nil {
		return
	}
	do(p.line)
	select {
	case p.line.Wake <- struct{}{}:
	default:
	}
}

// Take gives what is to be told, and forgets it.
func (b *Bus) Take(l *Line) (changed []string, moments []Event) {
	b.lock.Lock()
	defer b.lock.Unlock()
	changed, moments = slices.Sorted(maps.Keys(l.changed)), l.moments
	clear(l.changed)
	l.moments = nil
	return changed, moments
}
