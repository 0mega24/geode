package prices

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"log/slog"
	"strings"
	"sync/atomic"
	"time"

	"github.com/0mega24/geode/server/internal/q"
)

// How often to look. Hypixel says in lastUpdated when the data changed; the log shows it, so these can follow it.
// shortcut: the pace is a guess until it was measured on the running server.
const (
	bazaarEvery  = time.Minute
	auctionEvery = 5 * time.Minute // all pages, a few hundred MB an hour
	itemEvery    = 24 * time.Hour
	retryAfter   = 10 * time.Minute // for the item list, which has no second chance for a day
)

// Price of one item. What is not known is left out.
type Price struct {
	Buy  *float64 `json:"buy,omitempty"`
	Sell *float64 `json:"sell,omitempty"`
	Bin  *float64 `json:"bin,omitempty"`
	Npc  *float64 `json:"npc,omitempty"`
	// Since is when the bazaar lost the last offer, in milliseconds; 0 while there are offers.
	Since int64 `json:"since,omitempty"`
}

// List is the whole answer to the mod, made once for each change.
type List struct {
	At   time.Time
	Tag  string // ETag
	Body []byte
}

type Service struct {
	db   *q.Queries
	list atomic.Pointer[List]
	seen struct{ bazaar, auctions int64 }
}

func New(db *q.Queries) *Service { return &Service{db: db} }

// List is nil until there are prices.
func (s *Service) List() *List { return s.list.Load() }

// Run fetches until ctx ends. Everything happens on this one goroutine, so nothing is fetched twice at once.
func (s *Service) Run(ctx context.Context) {
	if err := s.publish(ctx); err != nil {
		slog.Error("no saved prices", "err", err)
	}
	var bazaarAt, auctionAt, itemAt time.Time // the next time of each
	tick := time.NewTicker(5 * time.Second)
	defer tick.Stop()
	for {
		now := time.Now()
		changed := false
		if now.After(itemAt) {
			itemAt = now.Add(itemEvery)
			if err := s.items(ctx); err != nil {
				itemAt = now.Add(retryAfter)
				slog.Warn("no item list", "err", err)
			}
			changed = true
		}
		if now.After(bazaarAt) {
			bazaarAt = now.Add(bazaarEvery)
			isNew, err := s.bazaar(ctx)
			if err != nil {
				slog.Warn("no bazaar", "err", err)
			}
			changed = changed || isNew
		}
		if now.After(auctionAt) {
			auctionAt = now.Add(auctionEvery)
			isNew, err := s.auctions(ctx)
			if err != nil {
				slog.Warn("no auctions", "err", err)
			}
			changed = changed || isNew
		}
		if changed {
			if err := s.keep(ctx); err != nil {
				slog.Error("prices not saved", "err", err)
			}
		}
		select {
		case <-ctx.Done():
			return
		case <-tick.C:
		}
	}
}

func (s *Service) items(ctx context.Context) error {
	var all items
	if err := get(ctx, "/resources/skyblock/items", &all); err != nil {
		return err
	}
	var p q.SetItemsParams
	seen := map[string]bool{}
	for _, item := range all.Items {
		id := strings.ReplaceAll(item.ID, ":", "-")
		// One statement may not write the same row twice.
		if id == "" || seen[id] {
			continue
		}
		seen[id] = true
		p.Items = append(p.Items, id)
		p.Names = append(p.Names, strings.TrimSpace(code.ReplaceAllString(item.Name, "")))
		p.Npcs = append(p.Npcs, item.Npc)
	}
	if len(p.Items) == 0 {
		return errors.New("the item list is empty")
	}
	return s.db.SetItems(ctx, p)
}

func (s *Service) bazaar(ctx context.Context) (bool, error) {
	var b bazaar
	if err := get(ctx, "/skyblock/bazaar", &b); err != nil {
		return false, err
	}
	offers := b.offers()
	if b.LastUpdated == s.seen.bazaar || len(offers) == 0 {
		return false, nil
	}
	slog.Debug("bazaar changed", "ms", b.LastUpdated-s.seen.bazaar)
	if err := s.saveBazaar(ctx, offers); err != nil {
		return false, err
	}
	s.seen.bazaar = b.LastUpdated
	return true, nil
}

func (s *Service) saveBazaar(ctx context.Context, offers map[string]offer) error {
	var p q.SetBazaarParams
	for id, o := range offers {
		p.Items = append(p.Items, id)
		p.Buys = append(p.Buys, o.Buy)
		p.Sells = append(p.Sells, o.Sell)
	}
	if err := s.db.SetBazaar(ctx, p); err != nil {
		return err
	}
	return s.db.MarkGone(ctx, p.Items)
}

// auctions reads all pages. When one of them fails the old prices stay, because the lowest of a part is not the lowest.
func (s *Service) auctions(ctx context.Context) (bool, error) {
	found := map[string][]float64{}
	first := int64(0)
	for page, pages := 0, 1; page < pages; page++ {
		var a auctionPage
		if err := get(ctx, fmt.Sprintf("/skyblock/auctions?page=%d", page), &a); err != nil {
			return false, err
		}
		if page == 0 {
			if first = a.LastUpdated; first == s.seen.auctions {
				return false, nil
			}
			pages = a.Pages
		}
		a.plain(found, time.Now())
	}
	if len(found) == 0 {
		return false, nil
	}
	var p q.SetBinsParams
	for id, prices := range found {
		p.Items = append(p.Items, id)
		p.Bins = append(p.Bins, lowest(prices))
	}
	if err := s.db.SetBins(ctx, p); err != nil {
		return false, err
	}
	s.seen.auctions = first
	return true, s.db.ClearBins(ctx, p.Items)
}

// keep writes the point of this hour for the graph and makes the new answer.
func (s *Service) keep(ctx context.Context) error {
	if err := s.db.KeepHour(ctx); err != nil {
		return err
	}
	if err := s.db.DropOldHours(ctx); err != nil {
		return err
	}
	return s.publish(ctx)
}

func (s *Service) publish(ctx context.Context) error {
	rows, err := s.db.Prices(ctx)
	if err != nil || len(rows) == 0 {
		return err
	}
	all := make(map[string]Price, len(rows))
	for _, r := range rows {
		p := Price{Buy: r.Buy, Sell: r.Sell, Bin: r.Bin, Npc: r.Npc}
		if r.GoneAt != nil {
			p.Since = r.GoneAt.UnixMilli()
		}
		if p != (Price{}) {
			all[r.Item] = p
		}
	}
	now := time.Now()
	body, err := json.Marshal(map[string]any{"at": now.UnixMilli(), "prices": all})
	if err != nil {
		return err
	}
	s.list.Store(&List{At: now, Tag: fmt.Sprintf(`"%d"`, now.UnixNano()), Body: body})
	return nil
}

// Thin leaves one point a day of the hours older than 14 days.
func (s *Service) Thin(ctx context.Context) error { return s.db.ThinHours(ctx) }
