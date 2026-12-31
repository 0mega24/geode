package prices

import (
	"bytes"
	"compress/gzip"
	"encoding/base64"
	"encoding/binary"
	"testing"
	"time"
)

// nbt writes just enough of the format for one item.
type nbt struct{ bytes.Buffer }

func (n *nbt) name(tag byte, name string) {
	n.WriteByte(tag)
	n.text(name)
}

func (n *nbt) text(s string) {
	_ = binary.Write(n, binary.BigEndian, uint16(len(s)))
	n.WriteString(s)
}

func item(count byte, extra func(*nbt)) string {
	var n nbt
	n.name(tagCompound, "")
	n.name(tagList, "i")
	n.WriteByte(tagCompound)
	_ = binary.Write(&n, binary.BigEndian, int32(1))
	n.name(tagByte, "Count")
	n.WriteByte(count)
	n.name(tagCompound, "tag")
	n.name(tagCompound, "ExtraAttributes")
	extra(&n)
	n.Write([]byte{0, 0, 0, 0})
	var out bytes.Buffer
	zip := gzip.NewWriter(&out)
	_, _ = zip.Write(n.Bytes())
	_ = zip.Close()
	return base64.StdEncoding.EncodeToString(out.Bytes())
}

func TestLowest(t *testing.T) {
	sword := item(2, func(n *nbt) { n.name(tagString, "id"); n.text("ASPECT_OF_THE_END") })
	pet := item(1, func(n *nbt) {
		n.name(tagString, "id")
		n.text("PET")
		n.name(tagString, "petInfo")
		n.text(`{"type":"BEE","tier":"EPIC"}`)
	})
	now := time.UnixMilli(1000)
	page := auctionPage{Auctions: []auction{
		{Bin: true, End: 2000, Price: 100, Item: sword},
		{Bin: true, End: 2000, Price: 80, Item: sword},
		{Bin: true, End: 500, Price: 2, Item: sword},
		{Bin: false, End: 2000, Price: 2, Item: sword},
		{Bin: true, End: 2000, Price: 7, Item: pet},
		{Bin: true, End: 2000, Price: 7, Item: "AAAA"},
	}}
	got := map[string][]float64{}
	page.plain(got, now)
	if len(got) != 2 || lowest(got["ASPECT_OF_THE_END"]) != 45 || lowest(got["BEE;3"]) != 7 {
		t.Fatal(got)
	}
}

func TestLowestIsMedianOfFivePlain(t *testing.T) {
	sword := func(extra string) string {
		return item(1, func(n *nbt) {
			n.name(tagString, "id")
			n.text("ASPECT_OF_THE_END")
			if extra != "" {
				n.name(tagInt, extra)
				_ = binary.Write(n, binary.BigEndian, int32(1))
			}
		})
	}
	var page auctionPage
	// The bait offer of 1 and the sixth price must not set it.
	for _, price := range []float64{90, 1, 110, 100, 5000, 120} {
		page.Auctions = append(page.Auctions, auction{Bin: true, End: 2000, Price: price, Item: sword("")})
	}
	for _, extra := range []string{
		"rarity_upgrades", "upgrade_level", "hot_potato_count", "gems", "ability_scroll", "skin",
		"wet_book_count", "farming_for_dummies_count", "levelable_overclocks", "polarvoid", "bookworm_books",
		"mithril_infusion", "tuned_transmission", "mana_disintegrator_count", "talisman_enrichment", "dye_item",
		"jalapeno_count", "ethermerge", "wood_singularity_count", "divan_powder_coating", "stats_book",
		"artOfPeaceApplied", "drill_part_upgrade_module", "drill_part_engine", "drill_part_fuel_tank",
	} {
		page.Auctions = append(page.Auctions, auction{Bin: true, End: 2000, Price: 2, Item: sword(extra)})
	}
	held := item(1, func(n *nbt) {
		n.name(tagString, "id")
		n.text("PET")
		n.name(tagString, "petInfo")
		n.text(`{"type":"BEE","tier":"EPIC","heldItem":"APPLE"}`)
	})
	page.Auctions = append(page.Auctions, auction{Bin: true, End: 2000, Price: 2, Item: held})
	got := map[string][]float64{}
	page.plain(got, time.UnixMilli(1000))
	if len(got) != 1 || lowest(got["ASPECT_OF_THE_END"]) != 100 {
		t.Fatal(got)
	}
}

func TestBazaarID(t *testing.T) {
	for in, want := range map[string]string{
		"ENCHANTMENT_ULTIMATE_WISE_5": "ULTIMATE_WISE;5", "INK_SACK:3": "INK_SACK-3", "LEATHER": "LEATHER",
	} {
		if got := bazaarID(in); got != want {
			t.Errorf("%s: %s", in, got)
		}
	}
}
