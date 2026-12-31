// Package ingest writes a batch of the mod to the database, each event once.
package ingest

import (
	"context"
	"encoding/json"
	"fmt"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/0mega24/geode/server/internal/message"
	"github.com/0mega24/geode/server/internal/q"
)

// Save writes all of a checked batch or nothing, and tells how many events were new. The mod sends a batch again
// when it did not hear the answer; the ids make the second time count nothing.
func Save(ctx context.Context, pool *pgxpool.Pool, events []message.Event) (int, error) {
	fresh := 0
	err := pgx.BeginFunc(ctx, pool, func(tx pgx.Tx) error {
		db := q.New(tx)
		for _, e := range events {
			isNew, err := save(ctx, db, e)
			if err != nil {
				return fmt.Errorf("%s %s: %w", e.Kind, e.ID, err)
			}
			if isNew {
				fresh++
			}
		}
		return nil
	})
	return fresh, err
}

func save(ctx context.Context, db *q.Queries, e message.Event) (bool, error) {
	at := e.Time()
	if err := db.SeeSession(ctx, q.SeeSessionParams{ID: e.Session, Profile: e.Profile, At: at}); err != nil {
		return false, err
	}
	data, err := e.Read()
	if err != nil {
		return false, err
	}
	kept, err := json.Marshal(data)
	if err != nil {
		return false, err
	}
	rows, err := db.AddEvent(ctx, q.AddEventParams{
		ID: e.ID, At: at, Profile: e.Profile, Session: e.Session, Kind: e.Kind, Data: kept,
	})
	if err != nil || rows == 0 {
		return false, err
	}
	return true, count(ctx, db, e, data)
}

// count adds a new event to the tables that are asked often. A kind that is not known here stays in events only.
func count(ctx context.Context, db *q.Queries, e message.Event, data message.Data) error {
	at := e.Time()
	switch d := data.(type) {
	case *message.Session:
		if e.Kind == "session_end" {
			return db.EndSession(ctx, q.EndSessionParams{ID: e.Session, At: at})
		}
	case *message.Gain:
		return db.AddGain(ctx, q.AddGainParams{
			Session: e.Session, At: at, Area: d.Area, What: d.What, Name: d.Name, Item: d.Item, Amount: d.Count,
		})
	case *message.Drop:
		return db.AddDrop(ctx, q.AddDropParams{
			ID: e.ID, At: at, Profile: e.Profile, Area: d.Area, Name: d.Name, Rarity: d.Rarity, MagicFind: d.MagicFind,
		})
	case *message.State:
		return db.AddMinute(ctx, q.AddMinuteParams{Session: e.Session, At: at, Area: d.Area})
	case *message.Goals:
		goals, err := json.Marshal(d.Goals)
		if err != nil {
			return err
		}
		return db.SetGoals(ctx, q.SetGoalsParams{Profile: e.Profile, At: at, Goals: goals})
	case *message.Stock:
		items, err := json.Marshal(d.Items)
		if err != nil {
			return err
		}
		return db.SetStock(ctx, q.SetStockParams{Profile: e.Profile, At: at, Items: items})
	case *message.Applied:
		return db.Applied(ctx, d.ID)
	}
	return nil
}
