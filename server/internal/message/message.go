// Package message is what the mod sends, as schema/batch.schema.json describes it.
package message

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"regexp"
	"strings"
	"time"
	"unicode/utf8"
)

// Schema is the version of the format.
const Schema = 1

// MostEvents fit in one batch.
const MostEvents = 500

// longest is the size in bytes of a name; they are part of a key, and Postgres takes no long keys.
const longest = 200

type Batch struct {
	Schema   int     `json:"schema"`
	Events   []Event `json:"events"`
	personal error
}

// UnmarshalJSON reads no events of another version, because their shape may be another. It looks for players in the
// whole text, because a field that is not known here is gone afterwards.
func (b *Batch) UnmarshalJSON(text []byte) error {
	var version struct {
		Schema int `json:"schema"`
	}
	if err := json.Unmarshal(text, &version); err != nil {
		return err
	}
	*b = Batch{Schema: version.Schema}
	if b.Schema != Schema {
		return nil
	}
	var all any
	if err := json.Unmarshal(text, &all); err != nil {
		return err
	}
	b.personal = personal("", all)
	type fields Batch
	return json.Unmarshal(text, (*fields)(b))
}

type Event struct {
	ID      string          `json:"id"`
	At      int64           `json:"at"` // milliseconds since 1970
	Profile string          `json:"profile"`
	Session string          `json:"session"`
	Kind    string          `json:"kind"`
	Data    json.RawMessage `json:"data"`
}

func (e Event) Time() time.Time { return time.UnixMilli(e.At) }

// Data is what an event of one kind holds.
type Data interface{ check() error }

type Gain struct {
	What  string  `json:"what"`
	Name  string  `json:"name"`
	Item  string  `json:"item,omitempty"`
	Area  string  `json:"area"`
	Count float64 `json:"count"`
}

type Drop struct {
	Name      string `json:"name"`
	Rarity    string `json:"rarity"`
	Area      string `json:"area"`
	MagicFind *int32 `json:"magicFind,omitempty"`
}

type State struct {
	Area  string   `json:"area"`
	Purse *float64 `json:"purse,omitempty"`
	Bits  *float64 `json:"bits,omitempty"`
}

type Goals struct {
	Goals []Goal `json:"goals"`
}

type Goal struct {
	Name   string `json:"name"`
	Item   string `json:"item,omitempty"`
	Amount int64  `json:"amount"`
	Have   int64  `json:"have"`
	Needs  []Need `json:"needs"`
}

type Need struct {
	Item   string `json:"item"`
	Name   string `json:"name"`
	Wanted int64  `json:"wanted"`
	Have   int64  `json:"have"`
}

type Stock struct {
	Items map[string]int64 `json:"items"`
}

type Applied struct {
	ID int64 `json:"id"`
}

// Session is the start or the end of one; the event itself says all.
type Session struct{}

// Other is the data of a kind that is not known here, as it came.
type Other struct{ json.RawMessage }

// kinds are the known kinds, with the fields that each must have.
var kinds = map[string]struct {
	empty func() Data
	needs []string
}{
	"session_start": {func() Data { return new(Session) }, nil},
	"session_end":   {func() Data { return new(Session) }, nil},
	"gain":          {func() Data { return new(Gain) }, []string{"what", "name", "area", "count"}},
	"drop":          {func() Data { return new(Drop) }, []string{"name", "rarity", "area"}},
	"state":         {func() Data { return new(State) }, []string{"area"}},
	"goals":         {func() Data { return new(Goals) }, []string{"goals"}},
	"stock":         {func() Data { return new(Stock) }, []string{"items"}},
	"applied":       {func() Data { return new(Applied) }, []string{"id"}},
}

var (
	uuid = regexp.MustCompile(`^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$`)
	kind = regexp.MustCompile(`^[a-z_]{1,30}$`)
	what = map[string]bool{"item": true, "coins": true, "points": true, "kill": true}
)

// Check says what is wrong with a batch. The mod puts a refused batch aside, so all that Postgres would refuse
// must be found here: an answer of 500 makes the mod send the same batch forever.
func (b Batch) Check(now time.Time) error {
	if b.Schema != Schema {
		return fmt.Errorf("schema version %d is not known, this server takes version %d", b.Schema, Schema)
	}
	if b.personal != nil {
		return b.personal
	}
	if len(b.Events) == 0 || len(b.Events) > MostEvents {
		return fmt.Errorf("%d events, allowed are 1 to %d", len(b.Events), MostEvents)
	}
	for i, e := range b.Events {
		if err := e.check(now); err != nil {
			return fmt.Errorf("event %d: %w", i, err)
		}
	}
	return nil
}

func (e Event) check(now time.Time) error {
	switch {
	case !uuid.MatchString(e.ID) || !uuid.MatchString(e.Session):
		return errors.New("id and session must be lowercase uuids")
	case !kind.MatchString(e.Kind):
		return errors.New("bad kind")
	case e.Profile == "" || len(e.Profile) > 40 || strings.IndexByte(e.Profile, 0) >= 0:
		return errors.New("bad profile")
	case e.At <= 0 || e.Time().After(now.Add(24*time.Hour)):
		return errors.New("bad time")
	case !bytes.HasPrefix(bytes.TrimSpace(e.Data), []byte("{")):
		return errors.New("data is no object")
	case !utf8.Valid(e.Data):
		return errors.New("data is no UTF-8")
	case bytes.Contains(e.Data, []byte(`\u0000`)):
		return errors.New("data has a zero character")
	}
	_, err := e.Read()
	return err
}

// Read gives the data as the type of its kind, without the fields that are not known here.
func (e Event) Read() (Data, error) {
	k, known := kinds[e.Kind]
	if !known {
		return Other{e.Data}, nil
	}
	var fields map[string]json.RawMessage
	if err := json.Unmarshal(e.Data, &fields); err != nil {
		return nil, err
	}
	for _, name := range k.needs {
		if value := fields[name]; value == nil || string(value) == "null" {
			return nil, fmt.Errorf("a %s needs %s", e.Kind, name)
		}
	}
	data := k.empty()
	if err := json.Unmarshal(e.Data, data); err != nil {
		return nil, err
	}
	return data, data.check()
}

func (g *Gain) check() error {
	if !what[g.What] || g.Name == "" {
		return errors.New("a gain needs what and name")
	}
	return short(g.Name, g.Item, g.Area)
}

func (d *Drop) check() error {
	if d.Name == "" {
		return errors.New("a drop needs a name")
	}
	return short(d.Name, d.Rarity, d.Area)
}

func (s *State) check() error { return short(s.Area) }

func (g *Goals) check() error {
	for _, goal := range g.Goals {
		if goal.Name == "" || goal.Needs == nil {
			return errors.New("a goal needs name and needs")
		}
	}
	return nil
}

func (*Stock) check() error   { return nil }
func (*Applied) check() error { return nil }
func (*Session) check() error { return nil }
func (Other) check() error    { return nil }

func short(texts ...string) error {
	for _, text := range texts {
		if len(text) > longest {
			return fmt.Errorf("a text is longer than %d bytes", longest)
		}
	}
	return nil
}
