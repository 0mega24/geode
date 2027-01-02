package dev.omega24.geode.hud

import dev.omega24.geode.core.plain
import dev.omega24.geode.core.readNumber
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.OwnPet
import dev.omega24.geode.game.Phone
import dev.omega24.geode.game.RomanLevels
import dev.omega24.geode.game.TabList
import dev.omega24.geode.game.TabList.Section
import dev.omega24.geode.game.TrueLevels
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.Locale

/** What a block of the tab list looks like on a card. The scoreboard and the tab list share it. */
object Cards {
    private val PET by HypixelValues.pattern("tab_list.pet")
    private val XP by HypixelValues.pattern("tab_list.pet_experience")
    private val POWDER by HypixelValues.pattern("tab_list.powder")

    private val IDLE = listOf("Not announced", "INACTIVE", "No rain!")

    /** Whether a value only says that nothing happens. */
    fun isIdle(value: String) = IDLE.any { it in value }

    fun head(title: String, value: String = "") = CardRow("§e$title", if (value.startsWith("§")) value else "§7$value")

    fun of(tab: TabList, section: Section): List<CardRow> =
        when (section.title) {
            "Commissions" -> commissions(tab)
            "Powders" -> listOf(head("Powder")) + section.lines.mapNotNull { powder(it) }
            "Pet" -> pet(section)
            else -> listOf(head(section.title, section.value)) + section.lines.map { line(it, section.title) }
        }

    /** [bars] is `all`, `started` or `none`. */
    fun commissions(tab: TabList, bars: String = "all", showDone: Boolean = true): List<CardRow> {
        val all = tab.commissions
        if (all.isEmpty()) return emptyList()
        val (done, open) = all.partition { it.percent >= 100 }
        return listOf(head("Commissions", "${done.size} of ${all.size}")) +
            open.map {
                val percent = "%.1f".format(Locale.ROOT, it.percent).removeSuffix(".0")
                if (bars == "none" || (bars == "started" && it.percent <= 0)) {
                    CardRow("§f${it.name}", "§f$percent%")
                } else {
                    CardRow("§f${it.name}", "§f$percent%", CardRow.LINE + 5, meter = it.percent / 100)
                }
            } +
            (if (showDone) done else emptyList()).map { work ->
                CardRow("§f${work.name}", "§adone").also { it.command = Phone.claim().orEmpty() }
            }
    }

    /** Null when the line is not about powder. [write] makes the text from the kind and how much you have. */
    fun powder(line: String, write: (String, String) -> String = { _, now -> now }): CardRow? {
        val (name, amount) = POWDER.find(line.plain)?.destructured ?: return null
        val powder = POWDERS.getValue(name)
        return CardRow("§f$name", "§${powder.color}${write(name, amount)}", icon = powder.icon)
    }

    /** The picture of a powder such as `Mithril Powder`. */
    fun powderIcon(name: String) = POWDERS.getValue(name.substringBefore(' ')).icon

    private fun pet(section: Section): List<CardRow> {
        val pet = section.lines.firstNotNullOfOrNull { PET.find(keepName(it)) }
            ?: return listOf(head("Pet")) + section.lines.map(CardRow::of)
        val (level, name) = pet.destructured
        val progress = section.lines.drop(1).map(String::trim)
        val first = progress.firstOrNull().orEmpty().replace("MAX LEVEL", MOST)
        return listOf(head("Pet", "level ${OwnPet.level(level, name)}"), CardRow(name, first, icon = petIcon(name))) +
            progress.drop(1).map(CardRow::of)
    }

    /** Your pet without a heading: its level stands beside its name, and its XP below it until it has all. */
    fun petLine(tab: TabList): List<CardRow>? {
        val rows = pet(tab.section("Pet") ?: return null)
        val (head, name) = rows.takeIf { it.size > 1 } ?: return null
        if (head.right.plain.isEmpty()) return rows.drop(1).take(2)
        val isMost = name.right.plain == MOST
        val level = CardRow(name.left, if (isMost) "${head.right} ${name.right}" else head.right, icon = name.icon)
        return if (isMost || name.right.isEmpty()) listOf(level) else listOf(level, CardRow(name.right))
    }

    /** Your pet with little room: its level, and how far the next one is. */
    fun shortPet(tab: TabList): List<CardRow> {
        val lines = tab.section("Pet")?.lines ?: return emptyList()
        val (level, name) = lines.firstNotNullOfOrNull { PET.find(keepName(it)) }?.destructured ?: return emptyList()
        val share = lines.firstNotNullOfOrNull { XP.find(it.plain) }?.let {
            val (now, nowUnit, next, nextUnit) = it.destructured
            ((readNumber(now + nowUnit) ?: 0.0) / (readNumber(next + nextUnit) ?: 1.0)).toFloat().coerceIn(0f, 1f)
        } ?: return listOf(CardRow(name, "§blevel ${OwnPet.level(level, name)}", icon = petIcon(name)))
        return listOf(
            CardRow(name, "§7level $level", CardRow.LINE + 4, petIcon(name), share),
            CardRow("§7to level ${level.toInt() + 1}", "§f${(share * 100).toInt()}%"),
        )
    }

    /** The head of the pet that is out, or null when the tab list does not say. */
    fun petHead(tab: TabList): ItemStack? {
        val lines = tab.section("Pet")?.lines ?: return null
        return lines.firstNotNullOfOrNull { PET.find(keepName(it)) }?.let { petIcon(it.groupValues[2]) }
    }

    /** The head of a pet such as `§6Bal`; its colour says how rare it is. Null while the items are not loaded. */
    private fun petIcon(name: String): ItemStack? {
        val tier = TIERS.indexOf(name.getOrNull(name.indexOf('§') + 1) ?: ' ').takeIf { it >= 0 } ?: return null
        val id = "${name.plain.filter { it.isLetter() || it in " -" }.trim().uppercase().replace(' ', '_')};$tier"
        return id.takeIf { SkyItems.catalog?.items?.containsKey(it) == true }?.let(SkyItems::stack)
    }

    private const val TIERS = "fa956d"
    private const val MOST = "max"

    /** Takes the colours out of `[Lvl 100]`, but not out of the name behind it. */
    private fun keepName(line: String): String {
        val end = line.indexOf(']')
        return if (end < 0) line else line.take(end).plain + line.drop(end)
    }

    /**
     * A line of the tab list, with the true level of what is past its highest one. A numeral is a number before its name
     * is cut off, as it says nothing alone.
     */
    fun line(line: String, title: String = ""): CardRow {
        val past = TrueLevels.tab(title, line.plain) ?: return CardRow.of(RomanLevels.inNumbers(line))
        val row = CardRow.of(line)
        val level = "§d${past.shown}"
        val share = "§7%.0f%%".format(Locale.ROOT, past.share * 100)
        val isBehind = row.right.plain.startsWith(past.written)
        return if (isBehind) {
            CardRow(row.left, "$level $share")
        } else {
            CardRow(row.left.replaceFirst(past.written, level), share)
        }
    }

    private class Powder(val color: Char, item: Item) {
        // Items are not ready yet when the modules start.
        val icon by lazy { ItemStack(item) }
    }

    // shortcut: the nearest vanilla items, until the user's own icons exist.
    private val POWDERS =
        mapOf(
            "Gemstone" to Powder('d', Items.DYE.red()),
            "Mithril" to Powder('a', Items.IRON_INGOT),
            "Glacite" to Powder('b', Items.PRISMARINE_CRYSTALS),
        )

    private val ISLANDS =
        mapOf(
            "Crystal Hollows" to 'd',
            "Dwarven Mines" to 'a',
            "Mineshaft" to 'b',
            "Hub" to 'b',
            "Private Island" to 'a',
            "Garden" to 'a',
            "The Park" to 'a',
            "The End" to 'd',
            "The Rift" to 'd',
            "Crimson Isle" to 'c',
            "Catacombs" to 'c',
            "Spider's Den" to 'c',
        )

    /** The name in the colour of the island. */
    fun island(name: String) = "§${ISLANDS[name] ?: 'e'}$name"
}
