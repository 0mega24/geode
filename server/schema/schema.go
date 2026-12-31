// Package schema holds what the server and the mod both read.
package schema

import _ "embed"

// Facts is the table of all facts that players may share.
//
//go:embed facts.json
var Facts []byte
