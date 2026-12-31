// Package migrations holds the goose migrations; they are also the schema for sqlc.
package migrations

import "embed"

//go:embed *.sql
var FS embed.FS
