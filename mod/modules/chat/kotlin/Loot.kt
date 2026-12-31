package dev.omega24.geode.module.chat

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.hud.About
import dev.omega24.geode.hud.ChatLine
import dev.omega24.geode.hud.Thing

/**
 * All that you get, added up: one line for each kind. A reward is a line such as `PRISTINE! You found ...`, or a block:
 * a head, a line for each thing and a divider, as for a chest, a tree gift and the bundle of the Nucleus. Only the head begins one: a skill level up has the same `REWARDS`. The
 * lines of a chest are after PowderMiningChatFilter of SkyHanni (LGPL-2.1) and recorded chat.
 */
class Loot(private val now: () -> Long = Dates::now) {
    private class Sum(val key: String, val about: About, val head: String, val color: Char, val picture: String) {
        val things = LinkedHashMap<String, Thing>()
        var times = 0
        var doubled = 0
        var last = 0L

        /** Whether it has a line in the chat, and whether that misses something. */
        var isTold = false
        var isNew = false

        fun add(all: List<Thing>) {
            for (thing in all) things[thing.key] = things[thing.key]?.plus(thing) ?: thing
            isNew = true
        }

        fun line(): ChatLine {
            val isMany = times > 1 && about != About.REWARD
            val note = "§2${if (times > 1) "$doubled " else ""}doubled".takeIf { doubled > 0 }
            val all = things.values.toList()
            return ChatLine(
                about,
                head + if (isMany) "s" else "",
                all,
                times,
                listOfNotNull(note),
                false,
                color,
                picture,
            )
        }
    }

    private val sums = LinkedHashMap<String, Sum>()

    /** The block that came last, whether it goes on, and whether it had a thing. */
    private var block: Sum? = null
    private var isOpen = false
    private var hasThings = false
    private var last = 0L

    /** Whether only the time ended it, as when the server stands still: the rest of the chest may still come. */
    private var isCut = false

    /** When the last thing out of a chest came. */
    private var gotAt = Long.MIN_VALUE / 2

    /** Lines of blocks whose divider never came. */
    private val late = ArrayDeque<Compact.Sum>()

    /**
     * Null when the line is not a part of a block, or is one that nobody knows. With [adds] it goes on with the blocks
     * before. [hover] is what shows when you point at the line.
     */
    fun read(coded: String, adds: Boolean, hover: () -> String? = { null }): Compact.Result? {
        val plain = coded.plain
        if (FOUND in plain || (LOOTED in plain && now() - gotAt <= SOON)) return Compact.Hide
        if (THING in plain) gotAt = now()
        time(plain)
        return next(coded, plain, adds, hover)
    }

    /** Ends the block that got no line for a while, or goes on with the one that ended so. */
    private fun time(plain: String) {
        if (now() - last > SOON) pause()
        if (isCut && now() - last <= PATIENCE && isRest(plain)) isOpen = true
        isCut = isCut && !isOpen
    }

    private fun next(coded: String, plain: String, adds: Boolean, hover: () -> String?): Compact.Result? {
        val about = head(plain)
        val open = block
        if (about != null) {
            begin(about, adds)
        } else if (DOUBLED in plain && now() - last <= SOON && open?.about == About.CHEST) {
            // It may come before or after the divider.
            open.doubled++
            if (!isOpen) return tell(open)
        } else if (!isOpen || open == null) {
            return null
        } else if (DIVIDER in plain) {
            isOpen = false
            return if (open.isNew) tell(open) else Compact.Hide
        } else if (!goesOn(open, coded, plain, hover)) {
            return null
        }
        last = now()
        return Compact.Hide
    }

    private fun pause() {
        if (isOpen) isCut = true
        isOpen = false
    }

    /** Only a chest has such lines, and none of them begins one. */
    private fun isRest(plain: String) =
        block?.about != About.GIFT && (THING in plain || REWARDS in plain || DIVIDER in plain)

    private fun head(plain: String) = when {
        CHEST in plain -> About.CHEST
        GIFT in plain -> About.GIFT
        NUCLEUS in plain -> About.NUCLEUS
        else -> null
    }

    private fun begin(about: About, adds: Boolean) {
        // The next one begins, although the one before has no end.
        if (isOpen && !hasThings && block?.about == about) return
        isOpen = true
        hasThings = false
        block = sum(about.name, about, NAMES.getValue(about), adds)
    }

    /** False when the line stays as it is: a creature that fell from a tree is no thing. */
    private fun goesOn(open: Sum, coded: String, plain: String, hover: () -> String?): Boolean {
        val things = if (open.about == About.GIFT) gift(coded, plain, hover) else chest(coded, plain)
        // A gift can have lines that nobody knows between the others; a chest ends there.
        if (things == null) isOpen = open.about == About.GIFT
        if (things.isNullOrEmpty()) return things != null
        if (!hasThings) open.times++
        hasThings = true
        open.add(things)
        open.last = now()
        return true
    }

    private fun chest(coded: String, plain: String): List<Thing>? {
        if (plain.isBlank() || REWARDS in plain) return emptyList()
        return if (THING in plain) Thing.read(coded)?.let(::listOf) else null
    }

    /** What you got stands in the hover, and its line says how many kinds that are. */
    private fun gift(coded: String, plain: String, hover: () -> String?): List<Thing>? {
        if (plain.isBlank() || GIFT_TEXT in plain) return emptyList()
        BONUS.find(plain)?.let { return listOfNotNull(Thing.read(coded.substringBeforeLast("("))).ifEmpty { null } }
        val kinds = GAINED
            .find(plain)
            ?.groupValues
            ?.get(1)
            ?.toInt() ?: return null
        val things = hover()?.lines().orEmpty().mapNotNull(Thing::read)
        return things.takeIf { it.size == kinds }
    }

    /** A line of its own that says what you got. It always adds up. */
    fun single(coded: String): Compact.Sum? {
        val plain = coded.plain
        val (word, found, gained) = REWARD.find(plain)?.destructured ?: return null
        if (DROP in plain) return null
        val parts = AND.split(found + gained)
        val things = parts.map { Thing.read(cut(coded, plain.indexOf(it), it.length)) ?: return null }
        // The last word of a thing has a large letter, that of `a Glacite Mineshaft portal` has not.
        if (things.any {
                it.name
                    .substringAfterLast(' ')
                    .first()
                    .isLowerCase()
            }
        ) {
            return null
        }
        val color = COLOR
            .find(coded)
            ?.groupValues
            ?.get(1)
            ?.single() ?: About.REWARD.color
        val sum = sum(word, About.REWARD, word.lowercase().replaceFirstChar(Char::uppercase), true, color)
        sum.times++
        sum.last = now()
        sum.add(things)
        return tell(sum)
    }

    /** So many letters of [coded], counted without its codes, which all stay. */
    private fun cut(coded: String, from: Int, length: Int): String {
        var at = 0
        return CODED.replace(coded) { if (it.value.length == 2 || at++ in from until from + length) it.value else "" }
    }

    /** The one that goes on, or a new one when there is none, or none for a while. */
    private fun sum(key: String, about: About, head: String, adds: Boolean, color: Char = about.color): Sum {
        val old = sums[key]
        if (old != null && adds && now() - old.last <= PAUSE) return old
        if (old?.isNew == true) late += tell(old)
        return Sum(key, about, head, color, PICTURES[head] ?: about.picture).also {
            it.last = now()
            sums[key] = it
        }
    }

    /**
     * The line of a block that ended without a divider, so that no reward is hidden and never told; null when there is
     * none. Asked again until then. With [isOver] nothing more can come, as in another world.
     */
    fun late(isOver: Boolean = false): Compact.Sum? {
        if (now() - last > SOON) pause()
        if (isOver) {
            isOpen = false
            isCut = false
        }
        return late.removeFirstOrNull()
            ?: sums.values.firstOrNull { it.isNew && !(isOpen && it === block) }?.let(::tell)
    }

    private fun tell(sum: Sum) = Compact.Sum(sum.line(), sum.key, isAgain = sum.isTold).also {
        sum.isTold = true
        sum.isNew = false
    }

    companion object {
        private val NAMES =
            mapOf(About.CHEST to "Chest", About.GIFT to "Tree gift", About.NUCLEUS to "Nucleus bundle")

        /** What the lines of blocks go by. */
        val BLOCKS = NAMES.keys.map { it.name }.toSet()

        /** All lines of a block come at once. */
        private const val SOON = 1000L

        /** So long may the server stand still in the middle of a chest. */
        private const val PATIENCE = 10_000L

        /** Without another one for so long you do something else. */
        private const val PAUSE = 5 * 60_000L
        private val CODED = Regex("§.|.")
        private val COLOR = Regex("§([0-9a-f])")

        /** Nothing in a line says how its thing looks; all others have the same picture. */
        private val PICTURES = mapOf("Pristine" to "amethyst_shard", "Compact" to "flint")
        private val FOUND by HypixelValues.pattern("chat.chest_found")
        private val LOOTED by HypixelValues.pattern("chat.chest_looted")
        private val CHEST by HypixelValues.pattern("chat.chest_head")
        private val REWARDS by HypixelValues.pattern("chat.chest_rewards")
        private val THING by HypixelValues.pattern("chat.chest_thing")
        private val DOUBLED by HypixelValues.pattern("chat.chest_doubled")
        private val NUCLEUS by HypixelValues.pattern("chat.nucleus_head")
        private val GIFT by HypixelValues.pattern("chat.gift_head")
        private val GIFT_TEXT by HypixelValues.pattern("chat.gift_text")
        private val GAINED by HypixelValues.pattern("chat.gift_gained")
        private val BONUS by HypixelValues.pattern("chat.gift_bonus")
        private val REWARD by HypixelValues.pattern("chat.reward")
        private val DROP by HypixelValues.pattern("chat.rare_drop")
        private val AND = Regex(",? (?:and )?(?=\\d+x )")
        private val DIVIDER = Regex("^▬{20,}$")
    }
}
