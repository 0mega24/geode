package message

import (
	"encoding/json"
	"os"
	"strings"
	"testing"
	"time"
)

func sample(t *testing.T) (Batch, string) {
	t.Helper()
	text, err := os.ReadFile("../../schema/batch.sample.json")
	if err != nil {
		t.Fatal(err)
	}
	var b Batch
	if err := json.Unmarshal(text, &b); err != nil {
		t.Fatal(err)
	}
	return b, string(text)
}

func TestCheck(t *testing.T) {
	b, text := sample(t)
	now := time.UnixMilli(b.Events[0].At)
	if err := b.Check(now); err != nil {
		t.Fatal(err)
	}
	for name, swap := range map[string][2]string{
		"other version": {`"schema": 1`, `"schema": 2`},
		"no uuid":       {`111111111102`, `x`},
		"zero":          {`"name": "Leather"`, `"name": "Lea\u0000ther"`},
		"wrong type":    {`"count": 768`, `"count": "768"`},
		"long name":     {`"name": "Leather"`, `"name": "` + strings.Repeat("x", 201) + `"`},
		"unknown what":  {`"what": "item"`, `"what": "thing"`},
	} {
		var bad Batch
		if err := json.Unmarshal([]byte(strings.Replace(text, swap[0], swap[1], 1)), &bad); err != nil {
			t.Fatal(name, err)
		}
		if bad.Check(now) == nil {
			t.Errorf("%s: no error", name)
		}
	}
}
