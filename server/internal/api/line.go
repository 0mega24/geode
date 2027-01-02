package api

import (
	"context"
	"crypto/sha256"
	"encoding/json"
	"errors"
	"log/slog"
	"math/rand/v2"
	"net/http"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"github.com/coder/websocket"

	"github.com/0mega24/geode/server/internal/bus"
	"github.com/0mega24/geode/server/internal/login"
	"github.com/0mega24/geode/server/internal/party"
	"github.com/0mega24/geode/server/internal/shared"
)

const (
	mostLine = 128 << 10 // bytes of one message; a report of a goal is the largest
	slowest  = 10 * time.Second
	heavy    = 10 // a message that costs the server or the others as much as so many facts
	mostID   = 64 // bytes of the id that a game gives a message; it is sent back
	aGoal    = "goal/"
)

// The tests have less time.
var (
	keepalive = 20 * time.Second
	silence   = 50 * time.Second // the game is gone then
)

// The topics that are no goal.
const (
	topicHere  = "here"
	topicParty = "party"
	topicMe    = "me"

	kindDeleted = "deleted"
)

var (
	errDead     = errors.New("the game does not answer")
	errMoved    = errors.New("the next version of the server is there")
	errNonsense = errors.New("this is no message")
	errSame     = errors.New("nothing is new to the game")
)

// line is one WebSocket of one player, from its first byte to its last.
type line struct {
	p     *Players
	conn  *websocket.Conn
	on    *bus.Line
	id    string
	token string
	heard atomic.Int64 // when, in milliseconds since 1970
	party party.Hearing
	pc    atomic.Value     // the public key of the PC, a string, once the game has said it
	goals map[string]known // what the game knows of each goal
}

// known is what need not be told again.
type known struct {
	all     [sha256.Size]byte            // what the game sees of it, without its own report and the PCs
	reports map[string][sha256.Size]byte // by account
	pcs     [sha256.Size]byte            // without the signatures
}

func (p *Players) line(w http.ResponseWriter, r *http.Request, id string) {
	ctx, on, err := p.Bus.Open(r.Context(), id)
	if err != nil {
		w.Header().Set("Retry-After", "60")
		http.Error(w, err.Error(), http.StatusServiceUnavailable)
		return
	}
	defer p.Bus.Close(id, on)
	var hearing sync.WaitGroup
	defer hearing.Wait()
	// The player may have deleted all after the first look.
	if p.who(w, r) == "" {
		return
	}
	l := &line{
		p: p, on: on, id: id, token: bearer(r), party: party.Hearing{ID: id},
		goals: map[string]known{},
	}
	l.pc.Store("")
	alive := func() { l.heard.Store(time.Now().UnixMilli()) }
	alive()
	l.conn, err = websocket.Accept(w, r, &websocket.AcceptOptions{
		OnPongReceived: func(context.Context, []byte) { alive() },
	})
	if err != nil {
		return // it has told the caller
	}
	defer func() { _ = l.conn.CloseNow() }()
	l.conn.SetReadLimit(mostLine)
	ctx, stop := context.WithCancelCause(ctx)
	defer stop(nil)
	defer context.AfterFunc(p.Closing, func() { stop(p.Closing.Err()) })() //nolint:contextcheck // the end of the server ends each line
	defer context.AfterFunc(p.Moving, func() {                             //nolint:contextcheck // as above
		time.AfterFunc(rand.N(LeaveWithin), func() { stop(errMoved) }) //nolint:gosec // no secret, only a spread
	})()
	hearing.Go(func() { stop(l.hear(ctx)) })
	err = l.tell(ctx)
	slog.Debug("a line ended", "err", err)
}

// hear reads until the line ends. Only who sends no message at all loses the line for it.
func (l *line) hear(ctx context.Context) error {
	for {
		_, text, err := l.conn.Read(ctx)
		if err != nil {
			return err
		}
		var e bus.Event
		if json.Unmarshal(text, &e) != nil || e.V != bus.Version || len(e.ID) > mostID {
			_ = l.conn.Close(websocket.StatusPolicyViolation, errNonsense.Error())
			return errNonsense
		}
		wait := l.p.Bus.Spend(l.id, cost(e))
		l.heard.Store(time.Now().Add(wait).UnixMilli()) // who has to wait is not silent
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-time.After(wait):
		}
		l.answer(e, l.take(ctx, e))
	}
}

func cost(e bus.Event) int {
	if e.Topic != topicParty || e.Kind != "fact" {
		return heavy + len(e.Data)/1024 // a large report is saved as a whole each time
	}
	var s party.Seen
	_ = json.Unmarshal(e.Data, &s) // what is wrong with it is said later
	return max(1, len(s.Facts))
}

// answer tells the game only what it has to know: that one with an id is done, or what will never be.
func (l *line) answer(e bus.Event, err error) {
	said := struct {
		ID  string `json:"id"`
		Why string `json:"why,omitempty"`
	}{ID: e.ID}
	kind := "done"
	switch {
	case err == nil && e.ID == "":
		return
	case err == nil:
	case shared.Refused(err) || errors.Is(err, errBadData) || refused(err):
		kind, said.Why = "refused", err.Error()
	default:
		slog.Error("a message failed", "topic", topicOf(e), "kind", e.Kind, "err", err)
		kind = "later"
	}
	l.p.Bus.Tell(l.id, event(topicMe, kind, "", said))
}

func topicOf(e bus.Event) string { topic, _, _ := strings.Cut(e.Topic, "/"); return topic }

var errBadData = errors.New("bad data")

// take does what a message says. One that this version does not know is left out, as the game may be newer.
func (l *line) take(ctx context.Context, e bus.Event) error {
	switch topic := topicOf(e); {
	case topic == topicHere && e.Kind == "party":
		return with(e, func(h party.Here) error { return bad(l.p.Party.Enter(l.id, h)) })
	case topic == topicParty && e.Kind == "fact":
		return with(e, func(s party.Seen) error { return bad(l.p.Party.See(l.id, s)) })
	case topic == topicParty && e.Kind == "ping":
		return with(e, l.ping)
	case topic == topicMe && e.Kind == "pc":
		return with(e, func(c shared.Card) error { return l.use(ctx, c) })
	case topic+"/" == aGoal:
		return l.goal(ctx, strings.TrimPrefix(e.Topic, aGoal), e)
	}
	return nil
}

func with[T any](e bus.Event, do func(T) error) error {
	var data T
	if err := json.Unmarshal(e.Data, &data); err != nil {
		return bad(err)
	}
	return do(data)
}

func bad(err error) error {
	if err == nil {
		return nil
	}
	return errors.Join(errBadData, err)
}

func (l *line) ping(at party.Ping) error {
	if err := at.Check(); err != nil {
		return bad(err)
	}
	var others []string
	at.Server, others = l.p.Party.Hearers(l.id)
	e := event(topicParty, "ping", l.id, at)
	for _, other := range others {
		l.p.Bus.Tell(other, e)
	}
	return nil
}

// use takes the public key of the PC. The goals of its player are told anew, as now there may be keys for it.
func (l *line) use(ctx context.Context, c shared.Card) error {
	ctx, stop := context.WithTimeout(ctx, slowest)
	defer stop()
	concerns, err := l.p.Shared.Use(ctx, l.id, c)
	if err != nil {
		return err
	}
	l.pc.Store(c.PC)
	l.p.changed(concerns)
	told := 0
	for _, accounts := range concerns {
		told += len(accounts)
	}
	l.p.Bus.Spend(l.id, told) // the next message waits for it
	return nil
}

// changed tells the players of each goal.
func (p *Players) changed(concerns map[string][]string) {
	for id, accounts := range concerns {
		for _, account := range accounts {
			p.Bus.Changed(account, aGoal+id)
		}
	}
}

func (l *line) goal(ctx context.Context, id string, e bus.Event) error {
	ctx, stop := context.WithTimeout(ctx, slowest)
	defer stop()
	var concerns []string
	var err error
	goals := l.p.Shared
	switch e.Kind {
	case "set":
		err = with(e, func(g shared.Goal) (err error) { concerns, err = goals.Put(ctx, id, l.id, g); return err })
	case "take":
		concerns, err = goals.Take(ctx, id, l.id)
	case "join":
		concerns, err = goals.Join(ctx, id, l.id)
	case "leave":
		err = with(e, func(how struct{ Forget bool }) (err error) {
			concerns, err = goals.Leave(ctx, id, l.id, how.Forget)
			return err
		})
	case "end":
		concerns, err = goals.End(ctx, id, l.id)
	case "report":
		err = with(e, func(r string) (err error) { concerns, err = goals.Report(ctx, id, l.id, r); return err })
	case "keys":
		err = with(e, func(k shared.Keys) (err error) { concerns, err = goals.Lock(ctx, id, l.id, k); return err })
	}
	if err != nil {
		return err
	}
	for _, account := range concerns {
		l.p.Bus.Changed(account, aGoal+id)
	}
	return nil
}

// tell is the only one that writes. All that stays true is told first, and then what is new, until the line ends.
func (l *line) tell(ctx context.Context) error {
	ids, err := l.p.Shared.Mine(ctx, l.id)
	if err != nil {
		return err
	}
	// A goal that is not in the list has ended while the game was away.
	if err := l.send(ctx, event(topicMe, "goals", "", map[string][]string{"ids": ids})); err != nil {
		return err
	}
	for _, id := range ids {
		l.p.Bus.Changed(l.id, aGoal+id)
	}
	tick := time.NewTicker(keepalive)
	defer tick.Stop()
	for {
		if err := l.news(ctx); err != nil {
			return err
		}
		select {
		case <-ctx.Done():
			return context.Cause(ctx)
		case <-l.on.Wake:
		case <-tick.C:
			// A token can be taken back while its player has a line. A lost database takes nobody's line.
			if _, err := l.p.Login.Account(ctx, l.token); errors.Is(err, login.ErrNo) {
				return errors.Join(err, l.send(ctx, event(topicMe, "ended", "", nil)))
			}
			if time.Since(time.UnixMilli(l.heard.Load())) > silence {
				return errDead
			}
			go func() {
				ctx, done := context.WithTimeout(ctx, keepalive)
				defer done()
				_ = l.conn.Ping(ctx) // heard knows whether it came back
			}()
		}
	}
}

func (l *line) news(ctx context.Context) error {
	for _, told := range l.p.Party.News(&l.party) {
		if err := l.send(ctx, event(topicParty, "fact", told.From, told)); err != nil {
			return err
		}
	}
	changed, moments := l.p.Bus.Take(l.on)
	for _, e := range moments {
		if err := l.send(ctx, e); err != nil {
			return err
		}
		if e.Topic == topicMe && e.Kind == kindDeleted {
			return bus.ErrHeld
		}
	}
	for _, topic := range changed {
		e, err := l.goalNow(ctx, topic)
		if errors.Is(err, errSame) {
			continue
		}
		if err != nil {
			// The next look at the token comes in 20 seconds, and by then the database may be back.
			slog.Error("a goal is not told", "err", err)
			time.AfterFunc(keepalive, func() { l.p.Bus.Changed(l.id, topic) })
			continue
		}
		if err := l.send(ctx, *e); err != nil {
			return err
		}
	}
	return nil
}

// goalNow is a goal as this player may see it, with the reports that the game does not have yet. Its own it gets only the
// first time: the game may have started anew, or be on another PC. When nothing is new to the game, it is errSame.
func (l *line) goalNow(ctx context.Context, topic string) (*bus.Event, error) {
	ctx, stop := context.WithTimeout(ctx, slowest)
	defer stop()
	v, err := l.p.Shared.See(ctx, strings.TrimPrefix(topic, aGoal), l.id, l.pc.Load().(string)) //nolint:forcetypeassert // it holds strings only
	if errors.Is(err, shared.ErrNo) {
		delete(l.goals, topic)
		e := event(topic, "end", "", nil)
		return &e, nil
	}
	if err != nil {
		return nil, err
	}
	before, isKnown := l.goals[topic]
	now := known{reports: map[string][sha256.Size]byte{}}
	mine, isIn := v.Members[l.id]
	if isIn {
		v.Members[l.id] = shared.Member{State: mine.State}
	}
	cards := v.PCs
	if now.pcs, err = sumOfPCs(cards); err != nil {
		return nil, err
	}
	v.PCs = nil
	if now.all, err = sum(v); err != nil {
		return nil, err
	}
	if isKnown && now.all == before.all && now.pcs == before.pcs {
		return nil, errSame
	}
	if _, is := before.reports[l.id]; isIn && !is {
		v.Members[l.id] = mine
	}
	if now.pcs != before.pcs {
		v.PCs = cards
	}
	for account, m := range v.Members {
		if now.reports[account], err = sum(m.Report); err != nil {
			return nil, err
		}
		if old, is := before.reports[account]; is && old == now.reports[account] {
			m.Report = nil
			v.Members[account] = m
		}
	}
	l.goals[topic] = now
	kind := "goal"
	if v.State == "asked" {
		kind = "asked"
	}
	e := event(topic, kind, "", v)
	return &e, nil
}

// sumOfPCs leaves the signatures out. A card that is signed anew says the same, and the next line has it.
func sumOfPCs(cards map[string][]json.RawMessage) ([sha256.Size]byte, error) {
	said := map[string][][2]string{}
	for account, all := range cards {
		said[account] = [][2]string{}
		for _, text := range all {
			var c shared.Card
			if err := json.Unmarshal(text, &c); err != nil {
				return [sha256.Size]byte{}, err
			}
			said[account] = append(said[account], [2]string{c.PC, c.Signs})
		}
	}
	return sum(said)
}

func sum(data any) ([sha256.Size]byte, error) {
	text, err := json.Marshal(data)
	return sha256.Sum256(text), err
}

func (l *line) send(ctx context.Context, e bus.Event) error {
	text, err := json.Marshal(e)
	if err != nil {
		return err
	}
	ctx, stop := context.WithTimeout(ctx, slowest)
	defer stop()
	return l.conn.Write(ctx, websocket.MessageText, text)
}

func event(topic, kind, from string, data any) bus.Event {
	text, err := json.Marshal(data)
	if err != nil {
		slog.Error("no message", "topic", topic, "kind", kind, "err", err)
	}
	return bus.Event{V: bus.Version, Topic: topic, Kind: kind, From: from, At: time.Now().UnixMilli(), Data: text}
}
