package message

import (
	"fmt"
	"regexp"
	"strings"
)

var (
	// The names of fields that hold a player or a lobby, in small letters without _ and -.
	personalField = regexp.MustCompile(`^(players?|player(name|id|uuid)|username|user|ign|nick|displayname|uuid|account|owner|` +
		`party|(party)?members?|lobby(id)?|server(id|name)?|instance)$`)
	colour = regexp.MustCompile(`§.`)
	// The same as chat.lobby and chat.ranked in data/values/chat.json, behind the colours.
	lobby  = regexp.MustCompile(`\b(?:m|M|L|mini|mega)\d+[A-Z]{1,3}\b`)
	ranked = regexp.MustCompile(`\[(?:(?:VIP|MVP|YOUTUBE|YT|ADMIN|GM|MOD|HELPER|OWNER|MOJANG|EVENTS|MCP|PIG|INNIT)\+*|\d{1,3})\] (?:\S )?\w{3,16}\b`)
	joins  = strings.NewReplacer("_", "", "-", "")
)

// personal finds the first place in decoded JSON that names a player or a lobby. The error says only where.
// shortcut: a bare name in a field like "name" looks like any item; the mod must not put one there.
func personal(place string, value any) error {
	switch v := value.(type) {
	case string:
		if text := colour.ReplaceAllString(v, ""); lobby.MatchString(text) || ranked.MatchString(text) {
			return notTaken(place)
		}
	case []any:
		for i, one := range v {
			if err := personal(fmt.Sprintf("%s[%d]", place, i), one); err != nil {
				return err
			}
		}
	case map[string]any:
		for key, one := range v {
			if personal("", key) != nil {
				return notTaken(place)
			}
			inside := strings.TrimPrefix(place+"."+key, ".")
			if personalField.MatchString(strings.ToLower(joins.Replace(key))) {
				return notTaken(inside)
			}
			if err := personal(inside, one); err != nil {
				return err
			}
		}
	}
	return nil
}

func notTaken(place string) error {
	return fmt.Errorf("%s: no player and no lobby is taken in", place)
}
