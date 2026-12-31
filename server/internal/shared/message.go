// Package shared keeps goals of several players and adds up what each of them has for it.
package shared

import (
	"errors"
	"fmt"
	"maps"
	"regexp"
)

// These stand in schema/together.schema.json too.
const (
	version    = 1
	mostItems  = 32
	mostGuests = 7
	mostChests = 500
	mostOfItem = 1_000_000_000_000
)

const (
	gained = "gained"
	owned  = "owned"
)

var (
	uuid  = regexp.MustCompile(`^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$`)
	item  = regexp.MustCompile(`^[A-Z0-9_:;.-]{1,64}$`)
	chest = regexp.MustCompile(`^[0-9a-f]{32}$`)
)

// Counts says how many of each item, by its SkyBlock id.
type Counts map[string]int64

// Goal is what its maker sends. It has no name of its own: players send each other no free text.
type Goal struct {
	Schema int      `json:"schema"`
	Counts string   `json:"counts"`
	Items  Counts   `json:"items"`
	Invite []string `json:"invite"`
}

// Report is what a member has for a goal, never a step: so twice, late or in another order it means the same.
type Report struct {
	Schema int              `json:"schema"`
	At     int64            `json:"at"`     // milliseconds since 1970; only for what is owned
	Totals Counts           `json:"totals"` // without what lies in chests
	Chests map[string]Chest `json:"chests"` // by a hash of island and place
}

// Chest is one on an island. Two members of a co-op both have it, so it counts once, as it was read last.
type Chest struct {
	Read  int64  `json:"read"` // milliseconds since 1970
	Items Counts `json:"items"`
}

// View is a goal as one player may see it. Have and Mine are empty for who did not join.
type View struct {
	ID      string   `json:"id"`
	Maker   string   `json:"maker"`
	Counts  string   `json:"counts"`
	Started int64    `json:"started"` // milliseconds since 1970
	State   string   `json:"state"`
	Items   Counts   `json:"items"`
	Have    Counts   `json:"have"`
	Mine    Counts   `json:"mine"`
	Members []string `json:"members"` // who joined
}

func (g Goal) check() error {
	switch {
	case g.Schema != version:
		return fmt.Errorf("schema %d is not %d", g.Schema, version)
	case g.Counts != gained && g.Counts != owned:
		return errors.New("counts is gained or owned")
	case len(g.Items) == 0:
		return errors.New("a goal needs an item")
	case g.Invite == nil || len(g.Invite) > mostGuests:
		return fmt.Errorf("%d invited, allowed are 0 to %d", len(g.Invite), mostGuests)
	}
	for _, id := range g.Invite {
		if !uuid.MatchString(id) {
			return errors.New("who is invited is no account")
		}
	}
	return g.Items.check(1)
}

func (r Report) check() error {
	switch {
	case r.Schema != version:
		return fmt.Errorf("schema %d is not %d", r.Schema, version)
	case r.At < 0:
		return errors.New("bad time")
	case r.Chests == nil || len(r.Chests) > mostChests:
		return fmt.Errorf("%d chests, allowed are 0 to %d", len(r.Chests), mostChests)
	}
	for id, c := range r.Chests {
		if !chest.MatchString(id) || c.Read < 1 {
			return errors.New("bad chest")
		}
		if err := c.Items.check(0); err != nil {
			return err
		}
	}
	return r.Totals.check(0)
}

func (c Counts) check(least int64) error {
	if c == nil || len(c) > mostItems {
		return fmt.Errorf("%d items, allowed are up to %d", len(c), mostItems)
	}
	for id, n := range c {
		if !item.MatchString(id) || n < least || n > mostOfItem {
			return errors.New("bad item or amount")
		}
	}
	return nil
}

// only leaves out what the goal does not ask for: it may have changed on the way, and the rest is not ours to know.
func (r Report) only(items Counts) Report {
	other := func(id string, _ int64) bool { _, asked := items[id]; return !asked }
	maps.DeleteFunc(r.Totals, other)
	for _, c := range r.Chests {
		maps.DeleteFunc(c.Items, other)
	}
	return r
}
