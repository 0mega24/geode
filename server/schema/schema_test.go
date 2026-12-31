package schema_test

import (
	"encoding/json"
	"fmt"
	"math"
	"os"
	"regexp"
	"slices"
	"strings"
	"testing"
	"unicode/utf8"
)

type object = map[string]any

func load(t *testing.T, name string, out any) {
	t.Helper()
	text, err := os.ReadFile(name)
	if err != nil {
		t.Fatal(err)
	}
	if err := json.Unmarshal(text, out); err != nil {
		t.Fatal(name, err)
	}
}

// The samples hold Go and Kotlin to the same messages. This holds the schema to the samples.
func TestSamplesFitTheSchema(t *testing.T) {
	var schema struct {
		Defs object `json:"$defs"`
	}
	var samples struct {
		Messages map[string]struct{ Good, Bad object }
	}
	load(t, "together.schema.json", &schema)
	load(t, "together.sample.json", &samples)
	for kind, s := range samples.Messages {
		rule := schema.Defs[kind].(object)
		for name, message := range s.Good {
			if err := fits(schema.Defs, rule, message); err != nil {
				t.Errorf("%s, %s: %v", kind, name, err)
			}
		}
		for name, message := range s.Bad {
			if fits(schema.Defs, rule, message) == nil {
				t.Errorf("%s, %s: the schema takes it", kind, name)
			}
		}
	}
}

// fits knows only the words of JSON Schema that our file uses, and stops at any other.
func fits(defs, rule object, v any) error {
	for word, want := range rule {
		ok := true
		switch word {
		case "title", "description", "format":
		case "properties":
			fields, _ := v.(object)
			for name, one := range fields {
				if inner, known := want.(object)[name].(object); known {
					if err := fits(defs, inner, one); err != nil {
						return fmt.Errorf("%s: %w", name, err)
					}
				}
			}
		case "additionalProperties":
			fields, _ := v.(object)
			for name, one := range fields {
				if err := fits(defs, want.(object), one); err != nil {
					return fmt.Errorf("%s: %w", name, err)
				}
			}
		case "allOf":
			for _, one := range want.([]any) {
				if err := fits(defs, one.(object), v); err != nil {
					return err
				}
			}
		case "if":
			if fits(defs, want.(object), v) == nil {
				if err := fits(defs, rule["then"].(object), v); err != nil {
					return err
				}
			}
		case "then":
		case "enum":
			ok = slices.Contains(want.([]any), v)
		case "minLength":
			text, is := v.(string)
			ok = !is || utf8.RuneCountInString(text) >= int(want.(float64))
		case "maxLength":
			text, is := v.(string)
			ok = !is || utf8.RuneCountInString(text) <= int(want.(float64))
		case "minItems":
			list, is := v.([]any)
			ok = !is || len(list) >= int(want.(float64))
		case "$ref":
			if err := fits(defs, defs[strings.TrimPrefix(want.(string), "#/$defs/")].(object), v); err != nil {
				return err
			}
		case "type":
			ok = isA(want.(string), v)
		case "const":
			ok = v == want
		case "minimum":
			n, number := v.(float64)
			ok = !number || n >= want.(float64)
		case "maximum":
			n, number := v.(float64)
			ok = !number || n <= want.(float64)
		case "minProperties":
			fields, is := v.(object)
			ok = !is || len(fields) >= int(want.(float64))
		case "maxProperties":
			fields, is := v.(object)
			ok = !is || len(fields) <= int(want.(float64))
		case "propertyNames":
			fields, _ := v.(object)
			for name := range fields {
				if err := fits(defs, want.(object), name); err != nil {
					return err
				}
			}
		case "pattern":
			text, is := v.(string)
			ok = !is || utf8.ValidString(text) && regexp.MustCompile(want.(string)).MatchString(text)
		case "maxItems":
			list, is := v.([]any)
			ok = !is || len(list) <= int(want.(float64))
		case "items":
			list, _ := v.([]any)
			for _, one := range list {
				if err := fits(defs, want.(object), one); err != nil {
					return err
				}
			}
		case "required":
			fields, _ := v.(object)
			for _, name := range want.([]any) {
				if _, there := fields[name.(string)]; !there {
					return fmt.Errorf("%s is missing", name)
				}
			}
		default:
			return fmt.Errorf("the test does not know %q", word)
		}
		if !ok {
			return fmt.Errorf("%v is not %s %v", v, word, want)
		}
	}
	return nil
}

func isA(kind string, v any) bool {
	switch v := v.(type) {
	case string:
		return kind == "string"
	case []any:
		return kind == "array"
	case object:
		return kind == "object"
	case float64:
		return kind == "number" || kind == "integer" && v == math.Trunc(v)
	}
	return false
}
