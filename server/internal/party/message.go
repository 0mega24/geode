// Package party passes facts between players who name each other. All of it is in memory.
package party

import (
	"encoding/json"
	"errors"
	"fmt"
	"regexp"
	"strconv"
	"strings"

	"github.com/0mega24/geode/server/schema"
)

// These stand in schema/together.schema.json too.
const (
	mostMembers = 32
	mostFacts   = 20
	edgeOfWorld = 30_000_000
	mostHeight  = 4096
)

var (
	account = regexp.MustCompile(`^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$`)
	server  = regexp.MustCompile(`^[A-Za-z0-9_-]{1,32}$`)
)

// Fact only becomes more true: the highest value wins, and a yes is 1.
type Fact struct {
	Scope string `json:"scope"`
	Kind  string `json:"kind"`
	Key   string `json:"key"`
	Value int    `json:"value"`
}

// Here is where a player is, and whom they name.
type Here struct {
	Server string   `json:"server"`
	Party  []string `json:"party"`
}

// Seen is what a player saw where they are.
type Seen struct {
	Facts []Fact `json:"facts"`
}

// Told is what a member hears. From is the account of the token, never a word of the sender.
type Told struct {
	From   string `json:"-"`
	Server string `json:"server"`
	Facts  []Fact `json:"facts"`
}

// Ping is a place that a member points at, in blocks. Server is written here, not by the member.
type Ping struct {
	Server string `json:"server"`
	X      int    `json:"x"`
	Y      int    `json:"y"`
	Z      int    `json:"z"`
}

// Check holds a ping to the world of the game.
func (p Ping) Check() error {
	if max(p.X, -p.X, p.Z, -p.Z) > edgeOfWorld || max(p.Y, -p.Y) > mostHeight {
		return errors.New("a place outside of the world")
	}
	return nil
}

func (h Here) check() error {
	switch {
	case !server.MatchString(h.Server):
		return errors.New("bad server")
	case h.Party == nil || len(h.Party) > mostMembers:
		return fmt.Errorf("%d members, allowed are 0 to %d", len(h.Party), mostMembers)
	}
	for _, id := range h.Party {
		if !account.MatchString(id) {
			return errors.New("a member is no account")
		}
	}
	return nil
}

func (s Seen) check() error {
	if len(s.Facts) == 0 || len(s.Facts) > mostFacts {
		return fmt.Errorf("%d facts, allowed are 1 to %d", len(s.Facts), mostFacts)
	}
	return nil
}

type rule struct {
	counts string
	table  map[string]int
}

var rules = readRules()

func readRules() map[[2]string]rule {
	var file struct {
		Kinds []struct{ Scope, Kind, Table, Counts string }
		// Each name with the highest number that it may have.
		Tables map[string]map[string]int
	}
	if err := json.Unmarshal(schema.Facts, &file); err != nil {
		panic(err)
	}
	out := map[[2]string]rule{}
	for _, k := range file.Kinds {
		out[[2]string{k.Scope, k.Kind}] = rule{k.Counts, file.Tables[k.Table]}
	}
	return out
}

func (f Fact) known() bool {
	r := rules[[2]string{f.Scope, f.Kind}]
	if r.counts == "value" {
		return f.Value >= 1 && f.Value <= r.table[f.Key]
	}
	name, number, _ := strings.Cut(f.Key, "/")
	n, err := strconv.Atoi(number)
	return err == nil && strconv.Itoa(n) == number && n >= 1 && n <= r.table[name] && f.Value == 1
}
