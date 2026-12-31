package shared

import (
	"encoding/json"
	"os"
	"testing"
)

func TestSamples(t *testing.T) {
	text, err := os.ReadFile("../../schema/together.sample.json")
	if err != nil {
		t.Fatal(err)
	}
	var samples struct {
		Messages map[string]struct{ Good, Bad map[string]json.RawMessage }
	}
	if err := json.Unmarshal(text, &samples); err != nil {
		t.Fatal(err)
	}
	for kind, read := range map[string]func([]byte) error{"setGoal": reads[Goal], "report": reads[Report]} {
		if len(samples.Messages[kind].Good) == 0 {
			t.Errorf("no samples of %s", kind)
		}
		for name, text := range samples.Messages[kind].Good {
			if err := read(text); err != nil {
				t.Errorf("%s, %s: %v", kind, name, err)
			}
		}
		for name, text := range samples.Messages[kind].Bad {
			if read(text) == nil {
				t.Errorf("%s, %s: no error", kind, name)
			}
		}
	}
}

func reads[T interface{ check() error }](text []byte) error {
	var message T
	if err := json.Unmarshal(text, &message); err != nil {
		return err
	}
	return message.check()
}
