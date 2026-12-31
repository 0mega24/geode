package party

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
		Facts    struct{ Known, Unknown map[string]Fact }
	}
	if err := json.Unmarshal(text, &samples); err != nil {
		t.Fatal(err)
	}
	read := func(text []byte) error {
		var s Say
		if err := json.Unmarshal(text, &s); err != nil {
			return err
		}
		return s.check()
	}
	for name, text := range samples.Messages["say"].Good {
		if err := read(text); err != nil {
			t.Errorf("%s: %v", name, err)
		}
	}
	for name, text := range samples.Messages["say"].Bad {
		if read(text) == nil {
			t.Errorf("%s: no error", name)
		}
	}
	for name, fact := range samples.Facts.Known {
		if !fact.known() {
			t.Errorf("%s is not known", name)
		}
	}
	for name, fact := range samples.Facts.Unknown {
		if fact.known() {
			t.Errorf("%s is known", name)
		}
	}
}
