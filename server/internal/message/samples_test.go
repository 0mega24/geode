package message

import (
	"encoding/json"
	"os"
	"strings"
	"testing"
	"time"
)

type samples map[string]map[string]map[string]json.RawMessage

func readSamples(t *testing.T) samples {
	t.Helper()
	text, err := os.ReadFile("../../schema/events.sample.json")
	if err != nil {
		t.Fatal(err)
	}
	var out samples
	if err := json.Unmarshal(text, &out); err != nil {
		t.Fatal(err)
	}
	return out
}

func take(text string) error {
	var b Batch
	if err := json.Unmarshal([]byte(text), &b); err != nil {
		return err
	}
	return b.Check(time.UnixMilli(1798409937000))
}

// The same samples hold the schema, in schema/events_test.go.
func TestSamples(t *testing.T) {
	for shape, groups := range readSamples(t) {
		for group, all := range groups {
			for name, one := range all {
				text := string(one)
				if shape == "event" {
					text = `{"schema":1,"events":[` + text + `]}`
				}
				if err := take(text); (err == nil) != (group == "good") {
					t.Errorf("%s, %s, %s: %v", shape, group, name, err)
				}
			}
		}
	}
}

// The mod writes the answer to its log, so it names the place and not the person.
func TestAnswerToABadBatch(t *testing.T) {
	all := readSamples(t)
	for name, c := range map[string]struct{ text, want string }{
		"newer version": {string(all["batch"]["bad"]["newer version"]), "schema version 2 is not known, this server takes version 1"},
		"player": {
			`{"schema":1,"events":[` + string(all["event"]["personal"]["player in the data"]) + `]}`,
			"events[0].data.player_name: no player and no lobby is taken in",
		},
	} {
		if err := take(c.text); err == nil || err.Error() != c.want || strings.Contains(err.Error(), "Anna") {
			t.Errorf("%s: %v", name, err)
		}
	}
}
