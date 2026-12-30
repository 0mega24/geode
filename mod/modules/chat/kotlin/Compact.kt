package dev.omega24.geode.module.chat

import dev.omega24.geode.data.Values

/** How much of a kind of message you want to see. */
enum class Show {
    FULL,
    SMALL,
    HIDDEN,
    ;

    val word = name.lowercase()
}

/** The kinds of messages that Hypixel sends again and again. Each one is a setting. */
enum class Topic(val title: String, val default: Show = Show.SMALL) {
    STASH("Stash"),
    CLAIMS("Rewards to claim"),
    SACKS("Sacks"),
    CHESTS("Treasure chests"),
    COMPACTOR("Compactor"),
    COMBO("Kill combos"),
    EXP("Event and guild XP"),
    DAILY("New day"),
    PETS("Autopet"),
    PHONE("Phone calls"),
    NPC("NPCs", Show.FULL),
    DEATHS("Deaths"),
    LOBBY("Lobby joins"),
    ERRORS("Errors and cooldowns"),
    WARNINGS("Safety warnings"),
    SALES("Fire sales"),
    ADS("Ads", Show.HIDDEN),
    TRAVEL("Warps and servers", Show.HIDDEN),
    PROFILE("Profile", Show.HIDDEN),
    LINES("Divider lines", Show.HIDDEN),
}

/**
 * What becomes of such a message. [Hide] and [Short] both leave it whole for the rest of Geode. Patterns that
 * other mods have too are from SkyHanni's ChatFilter (LGPL-2.1) and Skyblocker's chat filters (LGPL-3.0); the
 * rest is from recorded chat.
 */
class Compact(private val adds: () -> Boolean = { false }, private val wanted: (Topic) -> Show = Topic::default) {
    sealed interface Result

    data object Hide : Result

    /** One small line in its place, with `§` colours. */
    data class Short(val text: String) : Result

    /** A line for all of a chest. With [isAgain] it takes the place of the one before. */
    data class Chest(val text: String, val isAgain: Boolean) : Result

    /** [small] makes the small line; null when another message of the same topic says it already. */
    private class Rule(val topic: Topic, pattern: String, val small: (MatchResult, String) -> String?) {
        val pattern = Regex(pattern)
    }

    // "New day! Your Lottery buff changed!" comes first and the buff itself in the next message.
    private var buff = "Buff"
    private val loot = Loot()

    /** Null when the message stays as it is. [coded] has `§` colours. */
    fun read(coded: String): Result? {
        val chests = wanted(Topic.CHESTS)
        if (chests != Show.FULL) {
            loot.read(coded, adds())?.let { return if (chests == Show.HIDDEN) Hide else it }
        }
        val plain = coded.replace(CODE, "").trim()
        if (plain.isEmpty()) return if (wanted(Topic.LINES) == Show.FULL) null else Hide
        for (rule in RULES) {
            val found = rule.pattern.find(plain) ?: continue
            if (plain.startsWith("New day!")) buff = found.groupValues[1]
            return when (wanted(rule.topic)) {
                Show.FULL -> null
                Show.HIDDEN -> Hide
                Show.SMALL -> rule.small(found, coded)?.let { Short(it.replace("%buff", buff)) } ?: Hide
            }
        }
        return null
    }

    /** See [Loot.late]. */
    fun late(isOver: Boolean = false) = loot.late(isOver)?.takeIf { wanted(Topic.CHESTS) != Show.HIDDEN }

    companion object {
        private val CODE = Regex("§.")
        private val SALE_ITEM by Values.pattern("chat.fire_sale_item")
        private val SALE_TIME by Values.pattern("chat.fire_sale_time")

        /** The message itself, only smaller. */
        private val SAME = { _: MatchResult, coded: String -> coded.trim().replace("§l", "") }
        private val NOTHING = { _: MatchResult, _: String -> null }

        private fun same(topic: Topic, vararg patterns: String) = patterns.map { Rule(topic, it, SAME) }

        private fun gone(topic: Topic, vararg patterns: String) = patterns.map { Rule(topic, it, NOTHING) }

        private fun short(topic: Topic, pattern: String, text: String) =
            listOf(Rule(topic, pattern) { found, _ -> text.replace("$1", found.groupValues.getOrElse(1) { "" }) })

        private fun sale(coded: String): String {
            val items = SALE_ITEM.findAll(coded).map { it.groupValues[1].trim() }.toList()
            val left = SALE_TIME.find(coded.replace(CODE, ""))?.groupValues?.get(1) ?: "now"
            return "§cFire sale: ${items.joinToString("§7, ").ifEmpty { "§esomething new" }} §8- §7$left §8- §awarp"
        }

        /** The first that fits counts. A line of a person never starts like one of these. */
        private val RULES =
            short(
                Topic.STASH,
                """^You have ([\d,]+ (?:materials?|items?)) stashed away!$""",
                "§7Stash: §3$1 §8- §bpick up",
            ) +
                short(
                    Topic.STASH,
                    """^One or more items didn't fit in your inventory and were added to your (\w+) stash!""",
                    "§eInventory full, sent to the $1 stash §8- §bpick up",
                ) +
                gone(
                    Topic.STASH,
                    """^\(This totals [\d,]+ types? of (?:material|item)s? stashed!\)$""",
                    """^>>> CLICK HERE to pick (?:them|it) up! <<<$""",
                ) +
                short(
                    Topic.CLAIMS,
                    """^You have ([\d,]+) pending Bestiary Milestones? to be claimed!$""",
                    "§7Bestiary: §3$1 milestones §8- §6claim",
                ) +
                short(
                    Topic.CLAIMS,
                    """^You have ([\d,]+) unclaimed deliver(?:y|ies)!""",
                    "§6Jerry: §e$1 deliveries §8- §6claim",
                ) +
                gone(Topic.CLAIMS, """^>>> CLICK HERE to claim (?:them|it)! <<<$""") +
                same(
                    Topic.CLAIMS,
                    """^You have [\d,]+ unclaimed """,
                    """^Click here to view (?:it|them)!$""",
                    """^You have unspent Tokens of the """,
                ) +
                same(Topic.SACKS, """^\[Sacks]""") +
                same(Topic.COMPACTOR, """^COMPACT! """) +
                same(Topic.COMBO, """^\+\d+ Kill Combo""", """^Your Kill Combo has expired!""") +
                same(Topic.EXP, """^You earned [\d,]+ (?:Event EXP|GEXP)""") +
                gone(Topic.DAILY, """^New day! Your (.+) (?:buff|perk) changed!$""") +
                short(Topic.DAILY, """^New buff: (.+?)\.?$""", "§2%buff: §f$1") +
                same(Topic.PETS, """^Autopet equipped your """) +
                // Three messages with one more RING each; the same text makes them one line with a count.
                short(Topic.PHONE, """^✆ RING""", "§e✆ Ringing") +
                same(Topic.NPC, """^\[NPC] """) +
                same(Topic.DEATHS, """^☠ (?!SLAYER)""") +
                same(Topic.LOBBY, """^(?:>+ )?\S+(?: \S+)? (?:slid into|joined) the lobby!""") +
                same(
                    Topic.ERRORS,
                    """^There are blocks in the way!$""",
                    """^This ability is on cooldown for """,
                    """^(?:Command Failed: )?This command is on cooldown""",
                    """^This menu has been throttled! Please slow down""",
                    """^No \w+ Slayer Boss found!$""",
                ) +
                short(
                    Topic.WARNINGS,
                    """You should NEVER enter your Microsoft account""",
                    "§cHypixel warns: log in to Microsoft only on Microsoft's own site",
                ) +
                Rule(Topic.SALES, "FIRE SALE") { _, coded -> sale(coded) } +
                same(
                    Topic.ADS,
                    """^[A-Z][A-Z' ]+! (?:Temporarily earn|Earn) .+ (?:experience|XP|coins)""",
                    """^Welcome to Hypixel SkyBlock!$""",
                    """^Latest update: """,
                ) +
                same(
                    Topic.TRAVEL,
                    """^(?:Warping|Finding player|Sending a visit request)\.\.\.$""",
                    """^(?:Sending to server|Request join for (?:Dungeon )?Hub) .+""",
                    """^Warping you to your SkyBlock island\.\.\.$""",
                ) +
                same(Topic.PROFILE, """^You are playing on profile: """, """^Profile ID: """) +
                gone(Topic.LINES, """^[▬-]{20,}$""")
    }
}
