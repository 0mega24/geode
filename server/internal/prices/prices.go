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

// Fetcher belongs to the jobs: it asks Hypixel and writes what is new to the database.
type Fetcher struct {
	db   *q.Queries
	seen struct{ bazaar, auctions int64 }

	// Alive is called before each page of the auctions, as all of them together take long.
	Alive func()
	// Changed is called when the database has new prices.
	Changed func()
}

func NewFetcher(db *q.Queries) *Fetcher {
	return &Fetcher{db: db, Alive: func() {}, Changed: func() {}}
}

func (s *Fetcher) Items(ctx context.Context) error {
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
	if err := s.db.SetItems(ctx, p); err != nil {
		return err
	}
	return s.keep(ctx)
}

func (s *Fetcher) Bazaar(ctx context.Context) error {
	var b bazaar
	if err := get(ctx, "/skyblock/bazaar", &b); err != nil {
		return err
	}
	offers := b.offers()
	if b.LastUpdated == s.seen.bazaar || len(offers) == 0 {
		return nil
	}
	slog.Debug("bazaar changed", "ms", b.LastUpdated-s.seen.bazaar)
	if err := s.saveBazaar(ctx, offers); err != nil {
		return err
	}
	s.seen.bazaar = b.LastUpdated
	return s.keep(ctx)
}

func (s *Fetcher) saveBazaar(ctx context.Context, offers map[string]offer) error {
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

// Auctions reads all pages. When one of them fails the old prices stay, because the lowest of a part is not the lowest.
func (s *Fetcher) Auctions(ctx context.Context) error {
	found := map[string][]float64{}
	first := int64(0)
	for page, pages := 0, 1; page < pages; page++ {
		s.Alive()
		var a auctionPage
		if err := get(ctx, fmt.Sprintf("/skyblock/auctions?page=%d", page), &a); err != nil {
			return err
		}
		if page == 0 {
			if first = a.LastUpdated; first == s.seen.auctions {
				return nil
			}
			pages = a.Pages
		}
		a.plain(found, time.Now())
	}
	if len(found) == 0 {
		return nil
	}
	var p q.SetBinsParams
	for id, prices := range found {
		p.Items = append(p.Items, id)
		p.Bins = append(p.Bins, lowest(prices))
	}
	if err := s.db.SetBins(ctx, p); err != nil {
		return err
	}
	s.seen.auctions = first
	if err := s.db.ClearBins(ctx, p.Items); err != nil {
		return err
	}
	return s.keep(ctx)
}

// keep writes the point of this hour for the graph.
func (s *Fetcher) keep(ctx context.Context) error {
	if err := s.db.KeepHour(ctx); err != nil {
		return err
	}
	if err := s.db.DropOldHours(ctx); err != nil {
		return err
	}
	s.Changed()
	return nil
}

// Thin leaves one point a day of the hours older than 14 days.
func (s *Fetcher) Thin(ctx context.Context) error { return s.db.ThinHours(ctx) }

// Board is the list that the server shows.
type Board struct {
	db   *q.Queries
	list atomic.Pointer[List]
}

func NewBoard(db *q.Queries) *Board { return &Board{db: db} }

// List is nil until there are prices.
func (b *Board) List() *List { return b.list.Load() }

// Read takes the prices of the database.
func (b *Board) Read(ctx context.Context) error {
	rows, err := b.db.Prices(ctx)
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
	b.list.Store(&List{At: now, Tag: fmt.Sprintf(`"%d"`, now.UnixNano()), Body: body})
	return nil
}
