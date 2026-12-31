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
	version     = 1
	mostMembers = 32
	mostFacts   = 20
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

// Say is what a player sends: where they are, whom they name, what they saw.
type Say struct {
	Schema int      `json:"schema"`
	Server string   `json:"server"`
	Party  []string `json:"party"`
	Facts  []Fact   `json:"facts"`
}

// Told is what a member hears. From is the account of the token, never a word of the sender.
type Told struct {
	Server string `json:"server"`
	From   string `json:"from"`
	Facts  []Fact `json:"facts"`
}

func (s Say) check() error {
	switch {
	case s.Schema != version:
		return fmt.Errorf("schema %d is not %d", s.Schema, version)
	case !server.MatchString(s.Server):
		return errors.New("bad server")
	case s.Party == nil || len(s.Party) > mostMembers:
		return fmt.Errorf("%d members, allowed are 0 to %d", len(s.Party), mostMembers)
	case s.Facts == nil || len(s.Facts) > mostFacts:
		return fmt.Errorf("%d facts, allowed are 0 to %d", len(s.Facts), mostFacts)
	}
	for _, id := range s.Party {
		if !account.MatchString(id) {
			return errors.New("a member is no account")
		}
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
