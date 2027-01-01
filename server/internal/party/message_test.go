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
	for kind, read := range map[string]func([]byte) error{
		"here":  func(text []byte) error { return reads(text, Here.check) },
		"seen":  func(text []byte) error { return reads(text, Seen.check) },
		"place": func(text []byte) error { return reads(text, Ping.Check) },
	} {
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

func reads[T any](text []byte, check func(T) error) error {
	var message T
	if err := json.Unmarshal(text, &message); err != nil {
		return err
	}
	return check(message)
}
