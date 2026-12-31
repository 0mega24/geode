package ingest

import (
	"context"

	"github.com/0mega24/geode/server/internal/q"
)

// Clean drops what is kept no longer.
func Clean(ctx context.Context, db *q.Queries) error { return db.DropOldEvents(ctx) }
