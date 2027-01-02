package api

import (
	"bytes"
	"fmt"
	"net/http"
	"strings"
	"time"

	"github.com/0mega24/geode/server/internal/q"
)

// gauges writes the text format of Prometheus. Numbers that only go up here come from the database, so a restart
// of the server is no reset.
type gauges struct {
	bytes.Buffer
	last string
}

var escape = strings.NewReplacer(`\`, `\\`, `"`, `\"`, "\n", `\n`)

// add writes one value; labels are name and value in turn.
func (g *gauges) add(name, help string, value float64, labels ...string) {
	if g.last != name {
		fmt.Fprintf(g, "# HELP %s %s\n# TYPE %s gauge\n", name, help, name)
		g.last = name
	}
	pairs := make([]string, 0, len(labels)/2)
	for i := 0; i+1 < len(labels); i += 2 {
		pairs = append(pairs, fmt.Sprintf(`%s="%s"`, labels[i], escape.Replace(labels[i+1])))
	}
	fmt.Fprintf(g, "%s{%s} %g\n", name, strings.Join(pairs, ","), value)
}

func (h *Home) metrics(w http.ResponseWriter, r *http.Request) {
	ctx := r.Context()
	db := q.New(h.Pool)
	var g gauges
	on, err := db.IsOn(ctx)
	if err != nil {
		fail(w, r, err)
		return
	}
	playing := 0.0
	if on {
		playing = 1
	}
	g.add("geode_session_on", "1 while the game runs with the link", playing)
	states, err := db.LastState(ctx)
	if err != nil {
		fail(w, r, err)
		return
	}
	for _, s := range states {
		g.add("geode_purse_coins", "Coins in the purse", s.Purse, "profile", s.Profile)
	}
	for _, s := range states {
		g.add("geode_bits", "Bits", s.Bits, "profile", s.Profile)
	}
	rates, err := db.LiveRates(ctx)
	if err != nil {
		fail(w, r, err)
		return
	}
	for _, x := range rates {
		g.add("geode_rate_per_hour", "What came in the last 15 minutes, for an hour", x.PerHour,
			"profile", x.Profile, "what", x.What, "name", x.Name, "area", x.Area)
	}
	progress, err := db.LastProgress(ctx)
	if err != nil {
		fail(w, r, err)
		return
	}
	for _, p := range progress {
		group, name, ok := strings.Cut(p.Name, "/")
		// Collections are hundreds of series; Grafana reads those from the database.
		if group == "collection" {
			continue
		}
		if !ok {
			group, name = "other", p.Name
		}
		g.add("geode_progress", "XP and other numbers of the profile at the last pull", p.Value,
			"profile", p.Profile, "group", group, "name", name)
	}
	if l := h.Prices.List(); l != nil {
		g.add("geode_prices_age_seconds", "Age of the prices", time.Since(l.At).Seconds())
	}
	w.Header().Set("Content-Type", "text/plain; version=0.0.4; charset=utf-8")
	_, _ = w.Write(g.Bytes())
}
