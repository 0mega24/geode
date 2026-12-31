package shared

import "maps"

type member struct {
	account string
	state   string
	report  Report
}

// after is what counts when a new report comes: the highest total of what was gained, the newest of what is owned.
// A clock that is ahead must not win for ever, so nothing is newer than now.
func (r Report) after(old Report, owned bool, now int64) Report {
	if owned {
		r.At = min(r.At, now)
		for id, c := range r.Chests {
			c.Read = min(c.Read, now)
			r.Chests[id] = c
		}
		if r.At < old.At {
			return old
		}
		return r
	}
	best := maps.Clone(old.Totals)
	if best == nil {
		best = Counts{}
	}
	for id, n := range r.Totals {
		best[id] = max(best[id], n)
	}
	return Report{Schema: version, Totals: best}
}

// count adds up the members. What a member gained stays when they leave; what they own goes with them.
func count(items Counts, owned bool, members []member, me string) (have, mine Counts) {
	have, mine = Counts{}, Counts{}
	for id := range items {
		have[id], mine[id] = 0, 0
	}
	chests, my := map[string]Chest{}, map[string]Chest{}
	for _, m := range members {
		if m.state == invited || owned && m.state == left {
			continue
		}
		have.add(m.report.Totals)
		if m.account == me {
			mine.add(m.report.Totals)
			my = m.report.Chests
		}
		for id, c := range m.report.Chests {
			if known, is := chests[id]; !is || c.Read > known.Read {
				chests[id] = c
			}
		}
	}
	for id, c := range chests {
		have.add(c.Items)
		if _, is := my[id]; is {
			mine.add(c.Items)
		}
	}
	return have, mine
}

// add takes only the items that c has already, as the goal may ask for fewer than before.
func (c Counts) add(more Counts) {
	for id := range c {
		c[id] += more[id]
	}
}
