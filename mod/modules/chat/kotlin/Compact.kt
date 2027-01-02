package dev.omega24.geode.module.chat

import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.hud.About
import dev.omega24.geode.hud.ChatLine
import dev.omega24.geode.hud.ChatLines
import dev.omega24.geode.hud.Thing
import dev.omega24.geode.hud.Voice

/** The kinds of messages that Hypixel sends again and again. Each one is a setting. */
enum class Topic(val default: Show = Show.AUTO) {
    STASH,
    CLAIMS,
    SACKS,
    CHESTS,
    COMPACTOR,
    COMBO,
    COMMISSIONS,
    MILESTONES,
    EVENTS,
    RUNS,
    EXP,
    DAILY,
    PETS,
    PHONE,
    NPC(Show.FULL),
    DEATHS,
    EFFECTS,
    HITS,
    CONTEST,
    REWARDS(Show.FULL),
    SAFARI(Show.FULL),
    FACTORY,
    SHOWN(Show.FULL),
    LEGACY(Show.HIDDEN),
    LOBBY,
    ERRORS,
    WARNINGS,
    SALES,
    ADS(Show.HIDDEN),
    TRAVEL(Show.HIDDEN),
    PROFILE(Show.HIDDEN),
    LINES(Show.HIDDEN),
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
    /** Whether you want to hear of the death of this player. */
    private val isNear: (String) -> Boolean = { true },
    /** How many souls you have on this island; null when that is not known. */
    souls: () -> String? = { null },
    private val wanted: (Topic) -> Show = Topic::default,
) {
    sealed interface Result {
        /** What the line is about. A new one takes the place of the one before about the same. */
        val key: String? get() = null
    }

    data object Hide : Result

    /** One short line in its place, with `§` colours. */
    data class Short(val text: String, override val key: String? = null, val voice: Voice = About.SAID.voice) : Result

    /** A line of ours in its place. */
    data class Own(val line: ChatLine, override val key: String? = null) : Result

    /** Something to know about the line with this [key]: it goes to what shows when you point at it. */
    data class More(val text: String, override val key: String) : Result

    /** All that came of one kind. With [isAgain] it takes the place of the line about [key] before. */
    data class Sum(val line: ChatLine, override val key: String, val isAgain: Boolean) : Result

    /** Not shown for now: it is a part of something, and [End] says what becomes of all that was held. */
    data object Hold : Result

    /**
     * All that was held is [line], or comes back as it was when that is null. With [isNext] the message itself is the
     * first of the next block.
     */
    data class End(val line: ChatLine?, val isToast: Boolean = false, val isNext: Boolean = false) : Result

    /** A small alert in its place. */
    data class Toast(val text: String, override val key: String) : Result

    /** What would be a short line, as the [topic] is wanted. */
    private fun Result.of(topic: Topic): Result {
        val show = wanted(topic)
        return if (show == Show.TOAST) onCard() else show.voice?.let { inVoice(it) } ?: this
    }

    private fun Result.onCard() = when (this) {
        is Short -> Toast(text, key ?: text)
        is Own -> Toast(line.card, key ?: line.card)
        is Sum -> Toast(line.card, key)
        is End -> copy(isToast = true)
        is More -> Hide
        Hide, Hold, is Toast -> this
    }

    private fun Result.inVoice(voice: Voice) = when (this) {
        is Short -> copy(voice = voice)
        is Own -> copy(line = line.copy(voice = voice))
        is Sum -> copy(line = line.copy(voice = voice))
        is End -> copy(line = line?.copy(voice = voice))
        Hide, Hold, is More, is Toast -> this
    }

    /** [small] makes the short line; null when another message of the same topic says it already. */
    private class Rule(val topic: Topic, key: String, val small: (MatchResult, String) -> Result?) {
        private val patterns by HypixelValues.patterns("chat.$key")

        fun find(plain: String) = patterns.firstNotNullOfOrNull { it.find(plain) }
    }

    private val buffs = Buffs()
    private val loot = Loot()
    private val crystals = Crystals()
    private val ending = Ending()
    private val runs = RunEnd()
    private val contest = Contest()
    private val levels = Levels()
    private val soul = FoundSoul(souls)

    /** Null when the message stays as it is. [coded] has `§` colours, and so has [hover], which shows on it. */
    fun read(coded: String, hover: () -> String? = { null }): Result? {
        event(coded)?.let { return it }
        run(coded)?.let { return it }
        level(coded)?.let { return it }
        block(coded)?.let { return it }
        val chests = wanted(Topic.CHESTS)
        if (chests != Show.FULL) {
            val found = crystals.read(coded) ?: loot.read(coded, adds(), hover)
            if (found != null) return if (chests == Show.HIDDEN) Hide else found.of(Topic.CHESTS)
        }
        val plain = coded.plain.trim()
        soul.read(plain, coded.trim(), adds())?.let { return it }
        commission(plain)?.let { return it }
        safari(plain, coded)?.let { return it }
        if (BUFF_OFF in plain) return Hide
        if (BUFF_CHANGED in plain || BUFF in plain) return buff(plain)
        if (DEATH_OF.find(plain)?.let { isNear(it.groupValues[1]) } == false) return Hide
        if (plain.isEmpty()) return if (wanted(Topic.LINES) == Show.FULL) null else Hide
        for (rule in RULES) {
            val found = rule.find(plain) ?: continue
            return when (wanted(rule.topic)) {
                Show.FULL -> {
                    null
                }

                Show.HIDDEN -> {
                    Hide
                }

                Show.AUTO, Show.LOUD, Show.NORMAL, Show.QUIET, Show.TOAST -> {
                    (single(coded) ?: rule.small(found, coded) ?: Hide).of(rule.topic)
                }
            }
        }
        return single(coded)
    }

    private fun event(coded: String): Result? {
        val show = wanted(Topic.EVENTS)
        if (show == Show.FULL) return null
        return ending.read(coded)?.let { if (show == Show.HIDDEN) Hide else it.of(Topic.EVENTS) }
    }

    private fun run(coded: String): Result? {
        val show = wanted(Topic.RUNS)
        if (show == Show.FULL) return null
        return runs.read(coded)?.let { if (show == Show.HIDDEN) Hide else it.of(Topic.RUNS) }
    }

    private fun level(coded: String): Result? {
        val show = wanted(Topic.MILESTONES)
        if (show == Show.FULL) return null
        return levels.read(coded)?.let { if (show == Show.HIDDEN) Hide else it.of(Topic.MILESTONES) }
    }

    /** The rewards of contests that you claim at once. */
    private fun block(coded: String): Result? {
        val show = wanted(Topic.REWARDS)
        if (show == Show.FULL) return null
        return contest.read(coded)?.let { if (show == Show.HIDDEN) Hide else it }
    }

    private fun safari(plain: String, coded: String): Result? {
        val show = wanted(Topic.SAFARI)
        if (show == Show.FULL) return null
        val line = Safari.read(plain, coded) ?: return null
        return if (show == Show.HIDDEN) Hide else Own(line).of(Topic.SAFARI)
    }

    /** The line with its rewards takes the place of this one. */
    private fun commission(plain: String): Result? {
        val title = DONE
            .find(plain)
            ?.groupValues
            ?.get(1)
            ?.takeIf { it == it.uppercase() } ?: return null
        val show = wanted(Topic.COMMISSIONS)
        if (show == Show.FULL) return null
        if (show == Show.HIDDEN) return Hide
        val name = title.split(' ').joinToString(" ") { it.lowercase().replaceFirstChar(Char::uppercase) }
        val line =
            ChatLine(
                About.COMMISSION,
                "Commission done",
                listOf(Thing(name)),
                notes = listOf("§bclaim"),
                click = claim(),
            )
        return Sum(line, ChatLines.commission(title), isAgain = true).of(Topic.COMMISSIONS)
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
            Show.FULL -> {
                null
            }

            Show.HIDDEN -> {
                Hide
            }

            Show.AUTO, Show.LOUD, Show.NORMAL, Show.QUIET, Show.TOAST -> {
                if (buff == null) Hide else Own(buffs.line(buff)).of(Topic.DAILY)
            }
        }
    }

    /** What you should know on the [now] island that you came to. */
    fun arrived(now: String): List<Result> {
        if (now != last) soul.left()
        last = now
        return buffs.arrived(now).map { Own(it).of(Topic.DAILY) }
    }

    private var last = ""

    /** See [Loot.late] and [Ending.late]. */
    fun late(isOver: Boolean = false): Result? =
        ending.late(isOver)?.takeIf { wanted(Topic.EVENTS) != Show.HIDDEN }?.of(Topic.EVENTS)
            ?: runs.late(isOver)?.takeIf { wanted(Topic.RUNS) != Show.HIDDEN }?.of(Topic.RUNS)
            ?: levels.late(isOver)?.takeIf { wanted(Topic.MILESTONES) != Show.HIDDEN }?.of(Topic.MILESTONES)
            ?: contest.late(isOver)?.takeIf { wanted(Topic.REWARDS) != Show.HIDDEN }?.of(Topic.REWARDS)
            ?: loot.late(isOver)?.let {
                when {
                    it.key !in Loot.BLOCKS -> it
                    wanted(Topic.CHESTS) == Show.HIDDEN -> null
                    else -> it.of(Topic.CHESTS)
                }
            }

    companion object {
        private val BUFF_CHANGED by HypixelValues.pattern("chat.buff_changed")
        private val BUFF by HypixelValues.pattern("chat.buff")
        private val DEATH_OF by HypixelValues.pattern("chat.death_of")
        private val BUFF_OFF by HypixelValues.pattern("chat.buff_off")
        private val DONE by HypixelValues.pattern("mining.commission_done")
        private val SALE_ITEM by HypixelValues.pattern("chat.fire_sale_item")
        private val SALE_TIME by HypixelValues.pattern("chat.fire_sale_time")

        /** The message itself, only smaller. */
        private val SAME = { _: MatchResult, coded: String -> Short(coded.trim().replace("§l", "")) }
        private val NOTHING = { _: MatchResult, _: String -> null }

        private fun same(topic: Topic, key: String) = Rule(topic, key, SAME)

        private fun gone(topic: Topic, key: String) = Rule(topic, key, NOTHING)

        private fun own(topic: Topic, key: String, line: (String) -> ChatLine) =
            Rule(topic, key) { found, _ -> Own(line(found.groupValues.getOrElse(1) { "" })) }

        /** The effect in its own colour, and who threw the potion. */
        private fun effect(found: MatchResult, coded: String): Result {
            val (by, name) = found.destructured
            val color = coded.substringBefore(name).last().takeIf { it in "0123456789abcdef" }
            val notes = if (by.isEmpty()) emptyList() else listOf("§7by $by")
            return Own(ChatLine(About.TODAY, "Effect", listOf(Thing(name, color ?: 'f')), notes = notes))
        }

        /** Something that waits for you, and the click that is on the whole line. */
        private fun toDo(head: String, what: String, click: String) =
            ChatLine(About.TO_DO, head, listOf(Thing.read(what) ?: Thing(what)), notes = listOf("§b$click"))

        private fun sale(coded: String): Result {
            val items = SALE_ITEM.findAll(coded).mapNotNull { Thing.read(it.groupValues[1]) }.toList()
            val left = SALE_TIME.find(coded.plain)?.groupValues?.get(1) ?: "now"
            val things = items.ifEmpty { listOf(Thing("something new")) }
            return Own(ChatLine(About.WARNING, "Fire sale", things, notes = listOf("§7$left", "§bwarp")))
        }

        /**
         * The first that fits counts. A line of a person never starts like one of these. A phone sends three messages with
         * one more RING each; the same text makes them one line with a count.
         */
        private val RULES = listOf(
            Rule(Topic.STASH, "stashed") { found, _ ->
                val (what, kind) = found.destructured
                Own(toDo("Stash", what, "pick up"), "stash $kind")
            },
            Rule(Topic.STASH, "to_stash") { found, _ ->
                Own(toDo("Inventory full", "sent to the ${found.groupValues[1]} stash", "pick up"), "inventory full")
            },
            gone(Topic.STASH, "stash_rest"),
            own(Topic.CLAIMS, "milestones") { toDo("Bestiary", "$it milestones", "claim") },
            own(Topic.CLAIMS, "deliveries") { toDo("Jerry", "$it deliveries", "claim") },
            Rule(Topic.CLAIMS, "unclaimed") { found, _ ->
                val (count, what) = found.destructured
                Own(toDo("Unclaimed $what", count, "claim"), "unclaimed ${what.removeSuffix("s")}")
            },
            Rule(Topic.CLAIMS, "unclaimed_ends") { found, _ ->
                More("§c${found.value}", "unclaimed ${found.groupValues[1].lowercase()}")
            },
            Rule(Topic.CLAIMS, "traps") { found, _ ->
                val (count, traps) = found.destructured
                Own(toDo(traps, count, "collect"), "hunting traps")
            },
            gone(Topic.CLAIMS, "claim_click"),
            same(Topic.CLAIMS, "claims"),
            same(Topic.SACKS, "sacks"),
            same(Topic.COMPACTOR, "compactor"),
            same(Topic.COMBO, "combo"),
            same(Topic.EXP, "event_xp"),
            Rule(Topic.EXP, "event_level") { found, _ -> Short("§7${found.value}") },
            gone(Topic.EXP, "event_level_up"),
            same(Topic.PETS, "autopet"),
            Rule(Topic.PHONE, "ring") { _, _ -> Short("§e✆ Ringing") },
            Rule(Topic.CONTEST, "anita") { found, _ ->
                val (item, count, fortune) = found.destructured
                Own(ChatLine(About.TODAY, item, listOf(Thing("$count $fortune", '6'))))
            },
            same(Topic.CONTEST, "contest"),
            same(Topic.NPC, "npc"),
            same(Topic.DEATHS, "death"),
            Rule(Topic.EFFECTS, "effect", ::effect),
            Rule(Topic.HITS, "hits") { found, _ ->
                val (ability, enemies, damage) = found.destructured
                Short("§7$ability x$enemies §8- §c$damage")
            },
            same(Topic.HITS, "healed"),
            same(Topic.HITS, "ability_ready"),
            same(Topic.FACTORY, "factory"),
            same(Topic.SHOWN, "shown"),
            gone(Topic.LEGACY, "legacy"),
            same(Topic.LOBBY, "joined"),
            same(Topic.LOBBY, "party_left"),
            Rule(Topic.ERRORS, "cooldown") { _, coded -> Short(coded.trim(), "cooldown") },
            same(Topic.ERRORS, "errors"),
            own(Topic.WARNINGS, "safety") {
                ChatLine(About.WARNING, "Hypixel warns", listOf(Thing("only log in on Microsoft's own site")))
            },
            same(Topic.WARNINGS, "instance_closes"),
            Rule(Topic.SALES, "fire_sale") { _, coded -> sale(coded) },
            same(Topic.ADS, "ads"),
            same(Topic.TRAVEL, "travel"),
            same(Topic.PROFILE, "profile"),
            gone(Topic.CHESTS, "crystals_left"),
            gone(Topic.LINES, "divider"),
        )
    }
}
