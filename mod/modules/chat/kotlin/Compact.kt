package dev.omega24.geode.module.chat

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.hud.About
import dev.omega24.geode.hud.ChatLine
import dev.omega24.geode.hud.ChatLines
import dev.omega24.geode.hud.Thing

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
    CHESTS("Treasure chests and tree gifts"),
    COMPACTOR("Compactor"),
    COMBO("Kill combos"),
    COMMISSIONS("Finished commissions"),
    EVENTS("End of an event"),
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
class Compact(
    private val adds: () -> Boolean = { false },
    /** The island that you are on, for buffs that only count on some; null when you want to see them everywhere. */
    private val island: () -> String? = { null },
    /** What a click on the word `claim` runs. */
    private val claim: () -> String? = { null },
    private val wanted: (Topic) -> Show = Topic::default,
) {
    sealed interface Result

    data object Hide : Result

    /** One small line in its place, with `§` colours. */
    data class Short(val text: String) : Result

    /** A line of ours in its place. With a [key] it takes the place of the one before about the same fact. */
    data class Own(val line: ChatLine, val key: String? = null) : Result

    /** All that came of one kind. With [isAgain] it takes the place of the line about [key] before. */
    data class Sum(val line: ChatLine, val key: String, val isAgain: Boolean) : Result

    /** Not shown for now: it is a part of something, and [End] says what becomes of all that was held. */
    data object Hold : Result

    /** All that was held is [line], or comes back as it was when that is null. */
    data class End(val line: ChatLine?) : Result

    /** [small] makes the small line; null when another message of the same topic says it already. */
    private class Rule(val topic: Topic, pattern: String, val small: (MatchResult, String) -> Result?) {
        val pattern = Regex(pattern)
    }

    private val buffs = Buffs()
    private val loot = Loot()
    private val ending = Ending()

    /** Null when the message stays as it is. [coded] has `§` colours, and so has [hover], which shows on it. */
    fun read(coded: String, hover: () -> String? = { null }): Result? {
        event(coded)?.let { return it }
        val chests = wanted(Topic.CHESTS)
        if (chests != Show.FULL) {
            loot.read(coded, adds(), hover)?.let { return if (chests == Show.HIDDEN) Hide else it }
        }
        val plain = coded.replace(CODE, "").trim()
        commission(plain)?.let { return it }
        if (BUFF_OFF in plain) return Hide
        if (BUFF_CHANGED in plain || BUFF in plain) return buff(plain)
        if (plain.isEmpty()) return if (wanted(Topic.LINES) == Show.FULL) null else Hide
        for (rule in RULES) {
            val found = rule.pattern.find(plain) ?: continue
            return when (wanted(rule.topic)) {
                Show.FULL -> null
                Show.HIDDEN -> Hide
                Show.SMALL -> single(coded) ?: rule.small(found, coded) ?: Hide
            }
        }
        return single(coded)
    }

    private fun event(coded: String): Result? {
        val show = wanted(Topic.EVENTS)
        if (show == Show.FULL) return null
        return ending.read(coded)?.let { if (show == Show.HIDDEN) Hide else it }
    }

    /** The line with its rewards takes the place of this one. */
    private fun commission(plain: String): Result? {
        val title = DONE
            .find(plain)
            ?.groupValues
            ?.get(1)
            ?.takeIf { it == it.uppercase() } ?: return null
        val show = wanted(Topic.COMMISSIONS)
        if (show != Show.SMALL) return if (show == Show.FULL) null else Hide
        val name = title.split(' ').joinToString(" ") { it.lowercase().replaceFirstChar(Char::uppercase) }
        val line =
            ChatLine(
                About.COMMISSION,
                "Commission done",
                listOf(Thing(name)),
                notes = listOf("§bclaim"),
                click = claim(),
            )
        return Sum(line, ChatLines.commission(title), isAgain = true)
    }

    private fun single(coded: String) = if (adds()) loot.single(coded) else null

    private fun buff(plain: String): Result? {
        val show = wanted(Topic.DAILY)
        BUFF_CHANGED.find(plain)?.let { buffs.changed(it.groupValues[1]) }
        val buff = BUFF.find(plain)?.groupValues?.get(1)
        if (island()?.let(buffs::counts) == false) {
            if (buff != null && show != Show.HIDDEN) buffs.wait(buff)
            return Hide
        }
        return when (show) {
            Show.FULL -> null
            Show.HIDDEN -> Hide
            Show.SMALL -> if (buff == null) Hide else Own(buffs.line(buff))
        }
    }

    /** What you should know on the island that you came to. */
    fun arrived(island: String) = buffs.arrived(island)

    /** See [Loot.late] and [Ending.late]. */
    fun late(isOver: Boolean = false): Result? =
        ending.late(isOver)?.takeIf { wanted(Topic.EVENTS) != Show.HIDDEN }
            ?: loot.late(isOver)?.takeIf { it.key !in Loot.BLOCKS || wanted(Topic.CHESTS) != Show.HIDDEN }

    companion object {
        private val CODE = Regex("§.")
        private val BUFF_CHANGED by HypixelValues.pattern("chat.buff_changed")
        private val BUFF by HypixelValues.pattern("chat.buff")
        private val BUFF_OFF by HypixelValues.pattern("chat.buff_off")
        private val DONE by HypixelValues.pattern("mining.commission_done")
        private val SALE_ITEM by HypixelValues.pattern("chat.fire_sale_item")
        private val SALE_TIME by HypixelValues.pattern("chat.fire_sale_time")

        /** The message itself, only smaller. */
        private val SAME = { _: MatchResult, coded: String -> Short(coded.trim().replace("§l", "")) }
        private val NOTHING = { _: MatchResult, _: String -> null }

        private fun same(topic: Topic, vararg patterns: String) = patterns.map { Rule(topic, it, SAME) }

        private fun gone(topic: Topic, vararg patterns: String) = patterns.map { Rule(topic, it, NOTHING) }

        private fun own(topic: Topic, pattern: String, line: (String) -> ChatLine) =
            listOf(Rule(topic, pattern) { found, _ -> Own(line(found.groupValues.getOrElse(1) { "" })) })

        /** Something that waits for you, and the click that is on the whole line. */
        private fun toDo(head: String, what: String, click: String) =
            ChatLine(About.TO_DO, head, listOf(Thing.read(what) ?: Thing(what)), notes = listOf("§b$click"))

        private fun sale(coded: String): Result {
            val items = SALE_ITEM.findAll(coded).mapNotNull { Thing.read(it.groupValues[1]) }.toList()
            val left = SALE_TIME.find(coded.replace(CODE, ""))?.groupValues?.get(1) ?: "now"
            val things = items.ifEmpty { listOf(Thing("something new")) }
            return Own(ChatLine(About.WARNING, "Fire sale", things, notes = listOf("§7$left", "§bwarp")))
        }

        /** The first that fits counts. A line of a person never starts like one of these. */
        private val RULES =
            listOf(
                Rule(Topic.STASH, """^You have ([\d,]+ (material|item)s?) stashed away!$""") { found, _ ->
                    val (what, kind) = found.destructured
                    Own(toDo("Stash", what, "pick up"), "stash $kind")
                },
                Rule(
                    Topic.STASH,
                    """^One or more items didn't fit in your inventory and were added to your (\w+) stash!""",
                ) { found, _ ->
                    Own(
                        toDo("Inventory full", "sent to the ${found.groupValues[1]} stash", "pick up"),
                        "inventory full",
                    )
                },
            ) +
                gone(
                    Topic.STASH,
                    """^\(This totals [\d,]+ types? of (?:material|item)s? stashed!\)$""",
                    """^>>> CLICK HERE to pick (?:them|it) up! <<<$""",
                ) +
                own(Topic.CLAIMS, """^You have ([\d,]+) pending Bestiary Milestones? to be claimed!$""") {
                    toDo("Bestiary", "$it milestones", "claim")
                } +
                own(Topic.CLAIMS, """^You have ([\d,]+) unclaimed deliver(?:y|ies)!""") {
                    toDo("Jerry", "$it deliveries", "claim")
                } +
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
                same(Topic.PETS, """^Autopet equipped your """) +
                // Three messages with one more RING each; the same text makes them one line with a count.
                listOf(Rule(Topic.PHONE, """^✆ RING""") { _, _ -> Short("§e✆ Ringing") }) +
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
                own(Topic.WARNINGS, """You should NEVER enter your Microsoft account""") {
                    ChatLine(About.WARNING, "Hypixel warns", listOf(Thing("log in to Microsoft only on its own site")))
                } +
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
