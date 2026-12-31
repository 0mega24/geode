package dev.omega24.geode

import dev.omega24.geode.Seen.Companion.text
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.module.tooltips.Area
import dev.omega24.geode.module.tooltips.Design
import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Item
import dev.omega24.geode.module.tooltips.Option
import dev.omega24.geode.module.tooltips.Options
import dev.omega24.geode.module.tooltips.Way
import dev.omega24.geode.module.tooltips.isCost
import dev.omega24.geode.ui.components.Ink
import dev.omega24.geode.ui.components.pieces
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.Callable
import java.util.concurrent.ForkJoinPool
import kotlin.random.Random
import kotlin.test.assertTrue

/**
 * Every rule for every item: those of the pictures, and with `GEODE_RECORDINGS=<folder>` and `GEODE_NEU=<neu.zip>` all
 * that you ever saw and all that the item data has.
 */
class TooltipRulesTest {
    @TempDir
    lateinit var folder: Path

    /** A rule and an item; the item is laid out once for all of its rules. */
    private fun rules(items: List<Given>, all: List<Rule>, see: (Item) -> List<Seen>): List<DynamicTest> {
        val cards = items.associateWith { lazy { see(it.item) } }
        val pairs = all.flatMap { rule -> items.filter { rule.on(it.item) }.map { rule to it } }
        return each(pairs, { (rule, given) -> "$rule: ${given.key}" }) { (rule, given) ->
            broken(rule, cards.getValue(given).value)
        }
    }

    private fun broken(rule: Rule, cards: List<Seen>) =
        cards.firstNotNullOfOrNull { seen -> rule.wrong(seen)?.let { "$seen: $it" } }

    @TestFactory
    fun `every rule holds for the items of the pictures`() =
        rules(TooltipItems.real, TooltipRules.ALL, TooltipCards(TooltipItems.catalog(folder))::all)

    @TestFactory
    fun `every rule holds for all items`(): List<DynamicTest> {
        val (items, cards) = everything() ?: return emptyList()
        return broken(items, TooltipRules.ALL, cards::all)
    }

    /** One row for each rule: there are too many items. */
    private fun broken(items: List<Given>, rules: List<Rule>, see: (Item) -> List<Seen>): List<DynamicTest> {
        val found = parallel(items) { given ->
            val cards = see(given.item)
            rules.filter { it.on(given.item) }.mapNotNull { rule ->
                broken(rule, cards)?.let { rule to "${given.key}, $it" }
            }
        }.flatten().groupBy({ it.first }, { it.second })
        return each(rules) { rule -> found[rule]?.let { "${it.size} of ${items.size}: ${it.take(9)}" } }
    }

    /** Not on all processors: the game may run beside it. */
    private fun <A, B> parallel(given: List<A>, work: (A) -> B): List<B> = ForkJoinPool(THREADS).use { pool ->
        pool.submit(Callable { given.parallelStream().map(work).toList() }).get()
    }

    private fun everything(): Pair<List<Given>, TooltipCards>? {
        val catalog: Catalog = TooltipItems.allCatalog() ?: return null
        val seen = TooltipItems.recorded(hasId = true) ?: return null
        assertTrue(seen.size > 1000)
        return seen + TooltipItems.all(catalog) to TooltipCards(catalog)
    }

    private val buttons = mapOf(
        "a short one" to listOf("§aSettings", "§7View your settings.", "", "", "§eClick to view!"),
        "only a name" to listOf("§cOnly a name"),
        "longer than a card can be" to listOf(
            "§aList",
            "§7All of:",
            "§8 ■ §6" + "Golden goblins and others ".repeat(3),
            "  §7- §2" + "Powder ".repeat(9),
        ),
        "a bar" to listOf(
            "§aLevel",
            "",
            "§7Progress: §e52.7%",
            "§2§m§l              §f§m§l            §e843,839.8§6/§e1.6M",
            "",
        ),
        "a line and dark colours" to
            listOf("§dMayor", "§8§m                                      ", "§0Black §1and blue", "§a§lBold §7and not"),
        "a tall one" to listOf("§aLong") + (1..60).map { "§7Line $it" },
    ).map { (name, lines) -> Given(name, Item(lines, CompoundTag())) }

    private val plainCards = TooltipCards(null)

    private fun button(item: Item) = Window.ALL.map { plainCards.see(item, Keys.BUTTON, it) }

    @TestFactory
    fun `a button of a menu says the same as without us`() = rules(buttons, TooltipRules.BUTTON, ::button)

    @TestFactory
    fun `all recorded buttons say the same as without us`(): List<DynamicTest> {
        val all = TooltipItems.recorded(hasId = false) ?: return emptyList()
        assertTrue(all.size > 1000)
        return broken(
            all.filter {
                it.item.lines[0]
                    .plain
                    .isNotBlank()
            },
            TooltipRules.BUTTON,
            ::button,
        )
    }

    @TestFactory
    fun `a gem gives its numbers once, one for each rarity`(): List<DynamicTest> {
        val gem = TooltipItems.real.first { it.item.id == "FLAWLESS_RUBY_GEM" }.item
        val cards = TooltipCards(TooltipItems.catalog(folder))
        return each(listOf(Keys.NONE, Keys.ALT)) { keys ->
            val texts = TooltipItems.texts(cards.see(gem, keys, Window.ALL[0]).lines).map { it.trim() }
            "$texts".takeIf { texts.count { it == "Health +5 / 7 / 10 / 14 / 18 / 22" } != 1 }
        }
    }

    /** Another mod writes what it wants, and no line of it may leave the card. */
    @TestFactory
    fun `the lines of other mods are on the card, and break where it ends`() = each(Window.ALL) { window ->
        val texts =
            listOf("Another mod", "Obtained from a very long line that some other mod adds to each of your items")
        val lines = texts.map { text -> Component.literal(text).withStyle { it.withBold(true) }.visualOrderText }
        val card = plainCards.see(TooltipItems.real[0].item, Keys.ALT, window, others = lines)
        val others = card.marks.dropWhile { it.what !is Ink || text(it) != texts[0] }
        val said = others.joinToString(" ") { text(it).trim() }
        when {
            others.any { it.width > card.layout.inner } -> "one is ${others.maxOf { it.width }} wide"
            said != texts.joinToString(" ") -> said
            others.flatMap { (it.what as Ink).text.pieces() }.any { (_, style) -> !style.isBold } -> "not all is bold"
            else -> null
        }
    }

    @TestFactory
    fun `every row is whole on one of the pages`(): List<DynamicTest> {
        val all = Window.ALL.flatMap { window -> TooltipItems.real.map { it to window } }
        val tall = all
            .map { (given, window) ->
                given.key to plainCards.see(given.item, Keys.ALT, window, Options().apply { scroll = "pages" })
            }.filter { it.second.layout.isTall }
        assertTrue(tall.size > 9)
        return each(tall, { (key, seen) -> "$key ${seen.window}" }) { (_, seen) ->
            val card = seen.layout
            val pages = card.pages zip card.pages.drop(1) + card.content
            val cut = card.marks.find { mark -> pages.none { (from, end) -> mark.y >= from && mark.bottom <= end } }
            pages.find { (from, end) -> end - from !in 1..card.view }?.let { "$it is no page of ${card.view}" }
                ?: cut?.let { "${it.y} to ${it.bottom} in $pages" }
        }
    }

    /** Each [design][ways] with a style of the stats, on cards as narrow as you can set them. */
    private fun narrow(
        items: List<Given>,
        cards: TooltipCards,
        windows: List<Window>,
        ways: List<Pair<String, String>>,
    ): List<DynamicTest> {
        val all = windows.flatMap { window -> ways.map { window to it } }
        return each(all, { (window, way) -> "$way at $window" }) { (window, way) ->
            val wrong = parallel(items) { given ->
                listOf(Keys.NONE, Keys.ALT).mapNotNull { keys ->
                    val options = Options().apply {
                        design = way.first
                        stats = way.second
                        altStats = way.second
                    }
                    val seen = cards.see(given.item, keys, window, options)
                    TooltipRules.ALL.filter { it.always }.firstNotNullOfOrNull { rule ->
                        rule.wrong(seen)?.let { "$rule" to "${given.key}, $keys: $it" }
                    }
                }
            }.flatten().groupBy({ it.first }, { it.second })
            wrong.map { (rule, found) -> "$rule, ${found.size}: ${found.take(5)}" }.ifEmpty { null }?.toString()
        }
    }

    @TestFactory
    fun `nothing meets or leaves a narrow card`() = narrow(
        TooltipItems.real,
        plainCards,
        Window.NARROW,
        Design.ALL.keys.flatMap { design -> Options.STATS.map { design to it } },
    )

    @TestFactory
    fun `nothing meets or leaves a narrow card of any item`(): List<DynamicTest> {
        val (items, cards) = everything() ?: return emptyList()
        return narrow(items, cards, Window.NARROW.take(1), Design.ALL.keys.map { it to "columns" })
    }

    /** One of many ways to set all options; a [seed] always has the same. */
    private class Set(private val seed: Int) {
        private val random = Random(seed)
        val window = Window.ALL.random(random)
        val options = Options().apply {
            groups.values
                .flatten()
                .filter { it.id !in FIXED }
                .forEach(::pick)
        }

        @Suppress("UNCHECKED_CAST")
        private fun pick(option: Option<*>) = when (val kind = option.kind) {
            is Kind.Switch -> {
                (option as Option<Boolean>).value = random.nextBoolean()
            }

            is Kind.Choice -> {
                (option as Option<String>).value = kind.choices.random(random)
            }

            is Kind.Number -> {
                (option as Option<Int>).value = kind.range
                    .step(kind.step)
                    .toList()
                    .random(random)
            }

            is Kind.Order -> {
                (option as Option<List<String>>).value = kind.items.keys.shuffled(random)
            }

            else -> {
                Unit
            }
        }

        override fun toString() = "set $seed"
    }

    private fun options(items: List<Given>, cards: TooltipCards) = each((1..SETS).map(::Set)) { set ->
        parallel(items) { given ->
            listOf(Keys.NONE, Keys.SHIFT, Keys.ALT).firstNotNullOfOrNull { keys ->
                val seen = cards.see(given.item, keys, set.window, set.options)
                val wrong = TooltipRules.ALL.filter { it.always }.firstNotNullOfOrNull { rule ->
                    rule.wrong(seen)?.let { "$rule: $it" }
                }
                (wrong ?: Loss(seen, cards.enchants).find())?.let { "${given.key}, $seen: $it" }
            }
        }.filterNotNull().let { all -> "${all.size}: ${all.take(9)}".takeIf { all.isNotEmpty() } }
    }

    @TestFactory
    fun `no options lose a line or put one where another is`() = options(TooltipItems.real, plainCards)

    @TestFactory
    fun `no options do that with any item`(): List<DynamicTest> {
        val (items, cards) = everything() ?: return emptyList()
        return options(items, cards)
    }

    /** Looks for a line of the game that is gone with Alt, though nobody turned it off. */
    private class Loss(private val seen: Seen, private val enchants: Enchants) {
        private val way = Way(seen.options, isWhole = true)
        private val all = squeeze(seen.lines.flatMap { it.texts }.joinToString(""))

        /** A small line goes with the counter above it, and a cost with its ability. */
        fun find(): String? {
            if (!seen.keys.isWhole) return null
            var above: Area? = null
            for (block in TooltipItems.read(seen.item, enchants)) {
                val area = Area.of(block.section)
                val counter = above.takeIf { it == Area.COUNTERS && !block.isApart }
                val hasNoPart = area == Area.PARTS && TooltipRules.isNoPart(block.lines[0].plain)
                for ((i, line) in block.lines.withIndex()) {
                    val areas = listOf(area, counter, Area.ABILITIES.takeIf { isCost(line) })
                    if (areas.any(way::isAway) || (hasNoPart && i > 0 && way.isAway(Area.HELP))) continue
                    if (squeeze(left(line, i, area)) !in all) return "lost: $area, $line"
                }
                above = area
            }
            return null
        }

        /** What the options leave of a [line], which is number [at] of its block. */
        private fun left(line: String, at: Int, area: Area?): String {
            val text = line.plain
            return when (area) {
                null -> if (seen.options.hasStars) text else text.replace(TooltipRules.STARS, "")
                Area.STATS -> if (way.hasBrackets) text else text.substringBefore(" (")
                Area.GEMS, Area.BOOSTERS -> if (seen.options.hasLocked || "§8[" !in line) text else ""
                Area.ENCHANTS -> if (way.hasEnchantTexts) text else name(line)
                Area.ABILITIES -> if (at > 0 || way.hasClicks) text else ""
                Area.PARTS -> text.replace(MISSING, "$1 not installed")
                else -> text
            }
        }

        private fun name(line: String) = enchants.names(line, isFirst = true)?.first().orEmpty()
    }

    private companion object {
        /** So many sets of options. */
        const val SETS = 30
        const val THREADS = 6

        /** What the rules measure with. */
        val FIXED = setOf(
            "design",
            "size",
            "nameSize",
            "textSize",
            "enchantSize",
            "narrowest",
            "widest",
            "height",
            "line",
        )
        val MISSING = Regex("""^(?:\W )?(.+?)(?: NONE|: Not Installed)$""")
    }
}
