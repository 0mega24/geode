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
	rows, err := db.AddEvent(ctx, q.AddEventParams{
		ID: e.ID, At: at, Profile: e.Profile, Session: e.Session, Kind: e.Kind, Data: e.Data,
	})
	if err != nil || rows == 0 {
		return false, err
	}
	return true, count(ctx, db, e)
}

// count adds a new event to the tables that are asked often. A kind that is not known here stays in events only.
func count(ctx context.Context, db *q.Queries, e message.Event) error {
	at := e.Time()
	switch e.Kind {
	case "session_end":
		return db.EndSession(ctx, q.EndSessionParams{ID: e.Session, At: at})
	case "gain":
		g, err := message.Read[message.Gain](e)
		if err != nil {
			return err
		}
		return db.AddGain(ctx, q.AddGainParams{
			Session: e.Session, At: at, Area: g.Area, What: g.What, Name: g.Name, Item: g.Item, Amount: g.Count,
		})
	case "drop":
		d, err := message.Read[message.Drop](e)
		if err != nil {
			return err
		}
		return db.AddDrop(ctx, q.AddDropParams{
			ID: e.ID, At: at, Profile: e.Profile, Area: d.Area, Name: d.Name, Rarity: d.Rarity, MagicFind: d.MagicFind,
		})
	case "state":
		s, err := message.Read[message.State](e)
		if err != nil {
			return err
		}
		return db.AddMinute(ctx, q.AddMinuteParams{Session: e.Session, At: at, Area: s.Area})
	case "goals":
		g, err := message.Read[message.Goals](e)
		if err != nil {
			return err
		}
		return db.SetGoals(ctx, q.SetGoalsParams{Profile: e.Profile, At: at, Goals: g.Goals})
	case "stock":
		s, err := message.Read[message.Stock](e)
		if err != nil {
			return err
		}
		items, err := json.Marshal(s.Items)
		if err != nil {
			return err
		}
		return db.SetStock(ctx, q.SetStockParams{Profile: e.Profile, At: at, Items: items})
	case "applied":
		a, err := message.Read[message.Applied](e)
		if err != nil {
			return err
		}
		return db.Applied(ctx, a.ID)
	}
	return nil
}
