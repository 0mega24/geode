package profile

import (
	"encoding/json"
	"errors"
	"strings"
)

type answer struct {
	Success  bool   `json:"success"`
	Cause    string `json:"cause"`
	Profiles []struct {
		ID       string                     `json:"profile_id"`
		Name     string                     `json:"cute_name"`
		Selected bool                       `json:"selected"`
		Members  map[string]json.RawMessage `json:"members"`
		Banking  struct {
			Balance *float64 `json:"balance"`
		} `json:"banking"`
	} `json:"profiles"`
}

// Own is the owner's part of the profile that is played now.
type Own struct {
	ID     string
	Name   string
	Member json.RawMessage
	Values map[string]float64 // what the progress graphs show, such as skill/mining
}

// own cuts out the owner's part. The other members of a co-op are other people: nothing of them leaves this function.
func (a answer) own(player string) (Own, error) {
	if !a.Success {
		return Own{}, errors.New("hypixel says: " + a.Cause)
	}
	for _, p := range a.Profiles {
		member, ok := p.Members[player]
		if !p.Selected || !ok {
			continue
		}
		values, err := progress(member)
		if err != nil {
			return Own{}, err
		}
		if p.Banking.Balance != nil {
			values["bank"] = *p.Banking.Balance
		}
		return Own{ID: p.ID, Name: p.Name, Member: member, Values: values}, nil
	}
	return Own{}, errors.New("no selected profile with this player")
}

// progress reads the numbers that grow. The keys are those that Skyblocker reads (profileviewer2, LGPL-3.0).
// What the player has not begun, or hides in the API settings, is missing.
func progress(member json.RawMessage) (map[string]float64, error) {
	var m struct {
		Player struct {
			Experience map[string]float64 `json:"experience"`
		} `json:"player_data"`
		Leveling struct {
			Experience *float64 `json:"experience"`
		} `json:"leveling"`
		Currencies struct {
			Purse *float64 `json:"coin_purse"`
		} `json:"currencies"`
		Slayer struct {
			Bosses map[string]struct {
				XP float64 `json:"xp"`
			} `json:"slayer_bosses"`
		} `json:"slayer"`
		Collection map[string]float64 `json:"collection"`
		Tree       struct {
			Experience map[string]float64 `json:"experience"`
		} `json:"skill_tree"`
		Dungeons struct {
			Types map[string]struct {
				Experience float64 `json:"experience"`
			} `json:"dungeon_types"`
		} `json:"dungeons"`
	}
	if err := json.Unmarshal(member, &m); err != nil {
		return nil, err
	}
	out := map[string]float64{}
	one := func(name string, value *float64) {
		if value != nil {
			out[name] = *value
		}
	}
	one("skyblock level", m.Leveling.Experience)
	one("purse", m.Currencies.Purse)
	for name, xp := range m.Player.Experience {
		out["skill/"+strings.ToLower(strings.TrimPrefix(name, "SKILL_"))] = xp
	}
	for name, xp := range m.Tree.Experience {
		out["tree/"+name] = xp // mining is the Heart of the Mountain
	}
	for name, boss := range m.Slayer.Bosses {
		out["slayer/"+name] = boss.XP
	}
	for name, count := range m.Collection {
		out["collection/"+strings.ReplaceAll(name, ":", "-")] = count
	}
	if d, ok := m.Dungeons.Types["catacombs"]; ok {
		out["skill/catacombs"] = d.Experience
	}
	return out, nil
}
