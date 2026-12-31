package profile

import (
	"encoding/json"
	"strings"
	"testing"
	"time"
)

func TestOwnLeavesOthersOut(t *testing.T) {
	var a answer
	err := json.Unmarshal([]byte(`{"success":true,"profiles":[
		{"cute_name":"Old","selected":false,"members":{"me":{}}},
		{"cute_name":"Apple","selected":true,"banking":{"balance":5},"members":{
			"me":{"player_data":{"experience":{"SKILL_MINING":7}},"slayer":{"slayer_bosses":{"zombie":{"xp":3}}}},
			"friend":{"note":"secret"}}}]}`), &a)
	if err != nil {
		t.Fatal(err)
	}
	own, err := a.own("me")
	if err != nil {
		t.Fatal(err)
	}
	if own.Name != "Apple" || strings.Contains(string(own.Member), "secret") {
		t.Fatal(own)
	}
	if v := own.Values; v["bank"] != 5 || v["skill/mining"] != 7 || v["slayer/zombie"] != 3 {
		t.Fatal(v)
	}
}

func TestDue(t *testing.T) {
	now := time.Now()
	for _, c := range []struct {
		kind string
		ago  time.Duration
		want bool
	}{
		{"state", 59 * time.Minute, false},
		{"state", time.Hour, true},
		{"session_end", 6 * time.Minute, true},
		{"session_start", time.Minute, false},
	} {
		if got := due(c.kind, now.Add(-c.ago), now); got != c.want {
			t.Errorf("%s after %s: %v", c.kind, c.ago, got)
		}
	}
}
