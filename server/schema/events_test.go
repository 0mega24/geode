package schema_test

import "testing"

// The server itself is held to the same samples in internal/message. What is personal no schema can say.
func TestEventSamplesFitTheSchema(t *testing.T) {
	var batch object
	var samples map[string]map[string]object
	load(t, "batch.schema.json", &batch)
	load(t, "events.sample.json", &samples)
	defs := batch["$defs"].(object)
	delete(batch, "$schema")
	delete(batch, "$id")
	delete(batch, "$defs")
	for shape, rule := range map[string]object{"event": defs["event"].(object), "batch": batch} {
		for group, good := range map[string]bool{"good": true, "bad": false} {
			for name, one := range samples[shape][group] {
				if err := fits(defs, rule, one); (err == nil) != good {
					t.Errorf("%s, %s, %s: %v", shape, group, name, err)
				}
			}
		}
	}
	var old any
	load(t, "batch.sample.json", &old)
	if err := fits(defs, batch, old); err != nil {
		t.Error("batch.sample.json:", err)
	}
}
