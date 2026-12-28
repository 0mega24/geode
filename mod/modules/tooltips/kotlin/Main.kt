package dev.omega24.geode.module.tooltips

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.game.Tooltip
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.hidden
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** More of what an item knows about itself. Each line is after Skyblocker (LGPL-3.0). */
class Main : Module() {
    override val page = Page.ITEMS
    override val title = "Item tooltips"

    private val enchants = Enchants.load()

    /** What does not change while you point at the item. */
    private class Read(
        val stack: ItemStack,
        val colored: Map<String, String>,
        val more: List<Component>,
        val missing: List<Component>,
        val sources: List<Component>,
    ) {
        /** The whole tooltip in its order, made again when the lines [from] the game or Shift are other ones. */
        var laid = emptyList<Line>()
        var from: List<Component>? = null
        var hadShift = false
    }

    /** A line of the tooltip. [chroma] is its text when it has letters that change their colour. */
    private class Line(private var text: Component, private val chroma: String? = null) {
        private var step = -1

        fun at(now: Int): Component {
            if (chroma != null && step != now) {
                step = now
                text = Chroma.paint(chroma, now)
            }
            return text
        }
    }

    override fun Scope.start() {
        var last: Read? = null
        // The item under the mouse can be the same one before and after you change a setting.
        val again: (Any) -> Unit = { last = null }
        val layout by setting("layout", "Stats", "columns", Kind.Choice(listOf("columns", "game")), again)
        val sources by setting(
            "sources",
            "Where stats come from",
            "shift",
            Kind.Choice(listOf("shift", "always", "off")),
            again,
        )
        val colors by switch("colors", "Colour enchants by level", changed = again)
        val chroma by switch("chroma", "Maxed enchants in all colours", changed = again)
        val missing by switch("missing", "Missing enchants with Shift", changed = again)
        val growing by switch("growing", "Enchant progress", changed = again)
        val quality by switch("quality", "Quality of dungeon items", changed = again)
        val date by switch("date", "The day you got it", changed = again)
        val color by switch("color", "Dye colour", changed = again)
        val museum by switch("museum", "Missing in the museum", false, changed = again)
        val id by switch("id", "SkyBlock id", false, changed = again)
        val scroll by switch("scroll", "Scroll tall tooltips")
        val given = Museum()
        Menus.filled.listen { if (museum) given.see(it.slots) }
        TallTooltip.own(this) { scroll }

        fun read(tip: Tooltip): Read {
            val data = tip.stack.hidden ?: CompoundTag()
            val on = data.getCompoundOrEmpty("enchantments").let { all ->
                all.keySet().associateWith { all.getIntOr(it, 0) }
            }
            // The game mixes its own colour into the lines of a tooltip, so only their text is the same.
            val top = if (chroma) Chroma.CODE else null
            val colored = if (on.isEmpty()) {
                emptyMap()
            } else {
                tip.stack
                    .get(DataComponents.LORE)
                    ?.lines()
                    .orEmpty()
                    .mapNotNull { line -> enchants.color(line.coded, top)?.let { line.plain to it } }
                    // Never another text than that of the item.
                    .filter { (text, coded) -> coded.replace(CODE, "") == text }
                    .toMap()
            }
            val more = buildList {
                if (growing) addAll(enchants.growing(on) { key -> data.getInt(key).orElse(null) })
                if (quality) quality(data)?.let(::add)
                if (date) date(data)?.let { add("§7Since §f$it") }
                if (color && data.getStringOr("id", "") != "") {
                    tip.stack.get(DataComponents.DYED_COLOR)?.let {
                        add("§7Colour §f#%06X".format(it.rgb() and 0xFFFFFF))
                    }
                }
                if (museum) {
                    given.see(listOf(tip.stack))
                    if (given.isMissing(tip.stack)) add("§7Not in your museum")
                }
                if (id) data.getStringOr("id", "").takeIf { it.isNotEmpty() }?.let { add("§8$it") }
            }
            val without =
                type(tip.stack)
                    ?.takeIf { on.isNotEmpty() }
                    ?.let { enchants.missing(it, on.keys, tip.stack.lore) }
                    .orEmpty()
            return Read(
                tip.stack,
                colored,
                more.map(Theme::paint),
                without.chunked(3).mapIndexed { i, names ->
                    Theme.paint((if (i == 0) "§cMissing: §7" else "§7") + names.joinToString(", "))
                },
                if (sources == "off") emptyList() else sources(tip, on).map(Theme::paint),
            )
        }

        fun lay(tip: Tooltip, read: Read, hasShift: Boolean) {
            read.from = tip.lines.toList()
            read.hadShift = hasShift
            val shown = if (layout == "columns") TwoColumns.lay(tip.lines) else tip.lines
            read.laid = buildList {
                for (line in shown) {
                    val coded = read.colored[line.plain].takeIf { colors }
                    add(Line(if (coded == null) line else Theme.paint(coded), coded?.takeIf { Chroma.CODE in it }))
                }
                if (sources == "always" || (sources == "shift" && hasShift)) read.sources.mapTo(this) { Line(it) }
                read.more.mapTo(this) { Line(it) }
                if (missing && hasShift) read.missing.mapTo(this) { Line(it) }
            }
        }
        Theme.changed.listen(again)
        SkyItems.changed.listen(again)
        Menus.tooltip.listen { tip ->
            val read = last?.takeIf { it.stack === tip.stack } ?: read(tip).also { last = it }
            val hasShift = Minecraft.getInstance().hasShiftDown()
            // Another mod may write a time that runs into the lines.
            if (read.from != tip.lines || read.hadShift != hasShift) lay(tip, read, hasShift)
            tip.lines.clear()
            val step = Chroma.step()
            read.laid.mapTo(tip.lines) { it.at(step) }
        }
    }

    /** What the stats on the item are made of. The numbers of the bare item and of the books are from the item data. */
    private fun sources(tip: Tooltip, on: Map<String, Int>): List<String> {
        val items = SkyItems.catalog?.items ?: return emptyList()
        val books = on.mapNotNull { (id, level) -> items["${id.uppercase()};$level"]?.lore }
        return Sources.read(
            tip.lines.map { it.coded },
            items[SkyItems.id(tip.stack)]?.lore.orEmpty(),
            books,
            on["efficiency"] ?: 0,
        )
    }

    /** `LEGENDARY DUNGEON SWORD` is a sword; what comes behind the rarity is the kind. */
    private fun type(stack: ItemStack) = stack.lore.asReversed().firstNotNullOfOrNull { line ->
        TYPE
            .find(line.trim())
            ?.groupValues
            ?.get(1)
            ?.replace(' ', '_')
    }

    private fun quality(data: CompoundTag): String? {
        val boost = data.getIntOr("baseStatBoostPercentage", 0).takeIf { it > 0 } ?: return null
        val floor = FLOORS.getOrNull(data.getIntOr("item_tier", -1))?.let { " §7from $it" }.orEmpty()
        return "§7Quality ${if (boost == 50) "§6" else "§f"}$boost/50$floor"
    }

    private fun date(data: CompoundTag): String? {
        val time = data.getLong("timestamp").map { Instant.ofEpochMilli(it) }.orElse(null)
            ?: data.getString("timestamp").orElse(null)?.let {
                runCatching { LocalDateTime.parse(it, OLD_DATE).toInstant(ZoneOffset.UTC) }.getOrNull()
            }
        return time?.let { DATE.format(it.atZone(ZoneId.systemDefault())) }
    }

    private companion object {
        val CODE = Regex("§.")
        val TYPE = Regex(
            """^(?:a )?(?:SHINY )?(?:VERY )?(?:COMMON|UNCOMMON|RARE|EPIC|LEGENDARY|MYTHIC|DIVINE|SPECIAL) (?:DUNGEON )?([A-Z ]+?)(?: a)?$""",
        )
        val FLOORS =
            listOf("the Entrance", "F1", "F2", "F3", "F4 or M1", "F5 or M2", "F6 or M3", "F7 or M4", "M5", "M6", "M7")
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
        val OLD_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d/yy h:mm a", Locale.ENGLISH)
    }
}
