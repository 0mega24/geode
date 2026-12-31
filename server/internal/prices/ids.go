package prices

import (
	"encoding/json"
	"fmt"
	"regexp"
	"slices"
	"strings"
)

// The mod names items as NotEnoughUpdates does, so all ids are changed to that form here and nowhere else.

var tiers = []string{"COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC"}

var book = regexp.MustCompile(`^ENCHANTMENT_(.+)_(\d+)$`)

// bazaarID turns ENCHANTMENT_ULTIMATE_WISE_5 into ULTIMATE_WISE;5 and INK_SACK:3 into INK_SACK-3.
// shortcut: shards stay SHARD_X, which the mod knows as ATTRIBUTE_SHARD_Y;1; join them with the NEU data when
// the mod shows prices of shards.
func bazaarID(id string) string {
	if m := book.FindStringSubmatch(id); m != nil {
		return m[1] + ";" + m[2]
	}
	return strings.ReplaceAll(id, ":", "-")
}

// auctionID gives the id and the count of the item in item_bytes. The same rules as SkyItems.id in the mod.
func auctionID(root compound) (string, int64) {
	list, _ := root["i"].([]any)
	if len(list) == 0 {
		return "", 0
	}
	item, _ := list[0].(compound)
	tag, _ := item["tag"].(compound)
	extra, _ := tag["ExtraAttributes"].(compound)
	id, _ := extra["id"].(string)
	count, _ := item["Count"].(int64)
	switch id {
	case "PET":
		info, _ := extra["petInfo"].(string)
		var pet struct{ Type, Tier string }
		tier := -1
		if json.Unmarshal([]byte(info), &pet) == nil {
			tier = slices.Index(tiers, pet.Tier)
		}
		if tier < 0 {
			return "", 0
		}
		return fmt.Sprintf("%s;%d", pet.Type, tier), count
	case "ENCHANTED_BOOK":
		return single(extra, "enchantments", ""), count
	case "RUNE", "UNIQUE_RUNE":
		return single(extra, "runes", "_RUNE"), count
	}
	return strings.ReplaceAll(id, ":", "-"), count
}

// added are the marks of what a buyer paid on top of the plain item. Compared with SkyBlockItemModifierUtils of
// SkyHanni (LGPL-2.1). A reforge and enchantments are left out: many items drop with them.
var added = []string{
	"rarity_upgrades", "upgrade_level", "dungeon_item_level", "hot_potato_count", "art_of_war_count", "gems",
	"ability_scroll", "power_ability_scroll", "skin", "wet_book_count", "farming_for_dummies_count",
	"levelable_overclocks", "polarvoid", "bookworm_books", "mithril_infusion", "tuned_transmission",
	"mana_disintegrator_count", "talisman_enrichment", "dye_item", "jalapeno_count", "ethermerge",
	"wood_singularity_count", "divan_powder_coating", "stats_book", "artOfPeaceApplied",
	"drill_part_upgrade_module", "drill_part_engine", "drill_part_fuel_tank",
}

func upgraded(root compound) bool {
	list, _ := root["i"].([]any)
	if len(list) == 0 {
		return false
	}
	item, _ := list[0].(compound)
	tag, _ := item["tag"].(compound)
	extra, _ := tag["ExtraAttributes"].(compound)
	if slices.ContainsFunc(added, func(mark string) bool { _, ok := extra[mark]; return ok }) {
		return true
	}
	info, _ := extra["petInfo"].(string)
	var pet struct{ HeldItem, Skin string }
	return json.Unmarshal([]byte(info), &pet) == nil && (pet.HeldItem != "" || pet.Skin != "")
}

// single names an item after the only thing in it. A book with two enchantments says nothing about one of them.
func single(extra compound, key, end string) string {
	inside, _ := extra[key].(compound)
	if len(inside) != 1 {
		return ""
	}
	for name, level := range inside {
		return fmt.Sprintf("%s%s;%v", strings.ToUpper(name), end, level)
	}
	return ""
}
