// Package prices fetches the public bazaar, auction and item data of Hypixel, which needs no key, and keeps it.
package prices

import (
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"regexp"
	"time"
)

const api = "https://api.hypixel.net/v2"

// mostBody is more than the largest answer, a page of a thousand auctions.
const mostBody = 64 << 20

var client = &http.Client{Timeout: 30 * time.Second}

func get(ctx context.Context, path string, out any) error {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, api+path, nil)
	if err != nil {
		return err
	}
	req.Header.Set("User-Agent", "geode-server")
	res, err := client.Do(req)
	if err != nil {
		return err
	}
	defer res.Body.Close()
	if res.StatusCode != http.StatusOK {
		return fmt.Errorf("%s answered %s", path, res.Status)
	}
	return json.NewDecoder(io.LimitReader(res.Body, mostBody)).Decode(out)
}

type order struct {
	Price float64 `json:"pricePerUnit"`
}

type bazaar struct {
	LastUpdated int64 `json:"lastUpdated"`
	Products    map[string]struct {
		Sell []order `json:"sell_summary"`
		Buy  []order `json:"buy_summary"`
	} `json:"products"`
}

// offer is what you pay and get at once. Hypixel names both sides after the button in the menu: buy_summary holds
// the offers that you buy from, the cheapest first, and sell_summary the orders that you sell to.
type offer struct{ Buy, Sell float64 }

func (b bazaar) offers() map[string]offer {
	out := make(map[string]offer, len(b.Products))
	for id, p := range b.Products {
		var o offer
		if len(p.Buy) > 0 {
			o.Buy = p.Buy[0].Price
		}
		if len(p.Sell) > 0 {
			o.Sell = p.Sell[0].Price
		}
		if o != (offer{}) {
			out[bazaarID(id)] = o
		}
	}
	return out
}

type auction struct {
	Bin     bool    `json:"bin"`
	Claimed bool    `json:"claimed"`
	End     int64   `json:"end"`
	Price   float64 `json:"starting_bid"`
	Item    string  `json:"item_bytes"`
}

type auctionPage struct {
	Pages       int       `json:"totalPages"`
	LastUpdated int64     `json:"lastUpdated"`
	Auctions    []auction `json:"auctions"`
}

// lowest adds the page to the lowest Buy It Now price of one of each item.
// shortcut: a much upgraded item counts as a plain one and one bait offer sets the price; take the median of the
// lowest few when a price is used for more than showing it.
func (p auctionPage) lowest(into map[string]float64, now time.Time) {
	for _, a := range p.Auctions {
		if !a.Bin || a.Claimed || a.End < now.UnixMilli() || a.Price <= 0 {
			continue
		}
		root, err := unpack(a.Item)
		if err != nil {
			continue
		}
		id, count := auctionID(root)
		if id == "" || count < 1 {
			continue
		}
		each := a.Price / float64(count)
		if old, ok := into[id]; !ok || each < old {
			into[id] = each
		}
	}
}

type items struct {
	Items []struct {
		ID   string  `json:"id"`
		Name string  `json:"name"`
		Npc  float64 `json:"npc_sell_price"`
	} `json:"items"`
}

// code is a colour in a name: a paragraph sign with a letter, or %%red%%.
var code = regexp.MustCompile(`§.|%%\w+%%`)
