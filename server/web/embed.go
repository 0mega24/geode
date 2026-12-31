// Package web holds the built page. `make server/web` fills dist.
package web

import "embed"

//go:embed all:dist
var FS embed.FS
