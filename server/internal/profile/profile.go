// Package profile pulls the owner's SkyBlock profile from the Hypixel API while they play.
//
// The policy (developer.hypixel.net/policies) forbids to poll players all the time, so nothing here runs by the
// clock: only an event of the mod can start a pull, and never when nobody plays.
package profile

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"net/url"
	"strings"
	"time"

	"github.com/0mega24/geode/server/internal/message"
	"github.com/0mega24/geode/server/internal/q"
)

const (
	between = time.Hour       // while a session goes on
	atEdge  = 5 * time.Minute // at its start and end, so a restart of the game pulls once
	fresh   = 10 * time.Minute
	most    = 64 << 20
)

type Puller struct {
	db     *q.Queries
	key    string
	player string // uuid without dashes, as the API writes it
	client http.Client
	last   time.Time
}

func New(db *q.Queries, key, player string) *Puller {
	return &Puller{
		db: db, key: key, player: strings.ToLower(strings.ReplaceAll(player, "-", "")),
		client: http.Client{
			Timeout: 30 * time.Second,
			// The key must not follow to another host.
			CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse },
		},
	}
}

// Word is what a saved batch says to the jobs, empty when nothing in it is from now.
func Word(events []message.Event, now time.Time) string {
	word := ""
	for _, e := range events {
		if now.Sub(e.Time()) > fresh {
			continue
		}
		switch {
		case e.Kind == "session_start" || e.Kind == "session_end":
			word = e.Kind
		case e.Kind == "state" && word == "":
			word = e.Kind
		}
	}
	return word
}

func due(kind string, last, now time.Time) bool {
	switch kind {
	case "state":
		return now.Sub(last) >= between
	case "session_start", "session_end":
		return now.Sub(last) >= atEdge
	}
	return false
}

// Take does what a word asks for. Any other word is for somebody else.
func (p *Puller) Take(ctx context.Context, word string) error {
	if p.last.IsZero() {
		last, err := p.db.LastPull(ctx)
		if err != nil {
			return err
		}
		p.last = last
	}
	now := time.Now()
	if !due(word, p.last, now) {
		return nil
	}
	// Also after a mistake: a refused key or a limit must not be asked again and again.
	p.last = now
	return p.pull(ctx, now)
}

func (p *Puller) pull(ctx context.Context, now time.Time) error {
	var a answer
	if err := p.get(ctx, "/skyblock/profiles", url.Values{"uuid": {p.player}}, &a); err != nil {
		return err
	}
	own, err := a.own(p.player)
	if err != nil {
		return err
	}
	museum, err := p.museum(ctx, own.ID)
	if err != nil {
		slog.Warn("no museum", "err", err)
	}
	err = p.db.SetProfile(ctx, q.SetProfileParams{Profile: own.Name, TakenAt: now, Member: own.Member, Museum: museum})
	if err != nil {
		return err
	}
	progress := q.AddProgressParams{Profile: own.Name, TakenAt: now}
	for name, value := range own.Values {
		progress.Names = append(progress.Names, name)
		progress.Values = append(progress.Values, value)
	}
	return p.db.AddProgress(ctx, progress)
}

// museum is nil when the player has none; the old one stays then.
func (p *Puller) museum(ctx context.Context, profile string) (json.RawMessage, error) {
	var a struct {
		Members map[string]json.RawMessage `json:"members"`
	}
	if err := p.get(ctx, "/skyblock/museum", url.Values{"profile": {profile}}, &a); err != nil {
		return nil, err
	}
	return a.Members[p.player], nil
}

func (p *Puller) get(ctx context.Context, path string, query url.Values, out any) error {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, "https://api.hypixel.net/v2"+path, nil)
	if err != nil {
		return err
	}
	req.URL.RawQuery = query.Encode()
	req.Header.Set("API-Key", p.key)
	req.Header.Set("User-Agent", "geode-server")
	res, err := p.client.Do(req)
	if err != nil {
		// The error of the client holds the whole address, and that has the player in it.
		if inner, is := errors.AsType[*url.Error](err); is {
			err = inner.Err
		}
		return fmt.Errorf("%s: %w", path, err)
	}
	defer res.Body.Close()
	if res.StatusCode != http.StatusOK {
		return fmt.Errorf("%s answered %s", path, res.Status)
	}
	return json.NewDecoder(io.LimitReader(res.Body, most)).Decode(out)
}
