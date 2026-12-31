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
	Schema int     `json:"schema"`
	Events []Event `json:"events"`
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

type Gain struct {
	What  string  `json:"what"`
	Name  string  `json:"name"`
	Item  string  `json:"item"`
	Area  string  `json:"area"`
	Count float64 `json:"count"`
}

type Drop struct {
	Name      string `json:"name"`
	Rarity    string `json:"rarity"`
	Area      string `json:"area"`
	MagicFind *int32 `json:"magicFind"`
}

type State struct {
	Area  string   `json:"area"`
	Purse *float64 `json:"purse"`
	Bits  *float64 `json:"bits"`
}

type Goals struct {
	Goals json.RawMessage `json:"goals"`
}

type Stock struct {
	Items map[string]int64 `json:"items"`
}

type Applied struct {
	ID int64 `json:"id"`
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
		return fmt.Errorf("schema %d is not %d", b.Schema, Schema)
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
	switch e.Kind {
	case "gain":
		g, err := Read[Gain](e)
		if err == nil && (!what[g.What] || g.Name == "") {
			err = errors.New("a gain needs what and name")
		}
		if err == nil {
			err = short(g.Name, g.Item, g.Area)
		}
		return err
	case "drop":
		d, err := Read[Drop](e)
		if err == nil && d.Name == "" {
			err = errors.New("a drop needs a name")
		}
		if err == nil {
			err = short(d.Name, d.Rarity, d.Area)
		}
		return err
	case "state":
		s, err := Read[State](e)
		if err == nil {
			err = short(s.Area)
		}
		return err
	case "goals":
		g, err := Read[Goals](e)
		if err == nil && !bytes.HasPrefix(g.Goals, []byte("[")) {
			err = errors.New("goals is no list")
		}
		return err
	case "stock":
		s, err := Read[Stock](e)
		if err == nil && s.Items == nil {
			err = errors.New("stock needs items")
		}
		return err
	case "applied":
		_, err := Read[Applied](e)
		return err
	}
	return nil
}

func short(texts ...string) error {
	for _, text := range texts {
		if len(text) > longest {
			return fmt.Errorf("a text is longer than %d bytes", longest)
		}
	}
	return nil
}

// Read gives the data of an event as the type of its kind.
func Read[T any](e Event) (T, error) {
	var out T
	err := json.Unmarshal(e.Data, &out)
	return out, err
}
