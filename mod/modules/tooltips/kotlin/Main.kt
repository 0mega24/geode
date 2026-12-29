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
import net.minecraft.network.chat.Style
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.enchantment.Enchantment
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.Optional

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
        /** The lines that the game writes for its own enchantments. [twice] are those that stand in the lore as well. */
        val game: Set<String>,
        val twice: Set<String>,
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
        val size by setting("size", "Tooltip size", 70, Kind.Number(50..100, 5, "%"))
        val compact by switch("compact", "Compact, all of it with Shift", changed = again)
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
        TallTooltip.own(this, { size }) { scroll }

        // The game mixes its own colour into the lines of a tooltip, so only their text is the same.
        fun top() = if (chroma) Chroma.CODE else null

        fun read(tip: Tooltip): Read {
            val data = tip.stack.hidden ?: CompoundTag()
            val on = data.getCompoundOrEmpty("enchantments").let { all ->
                all.keySet().associateWith { all.getIntOr(it, 0) }
            }
            val colored = if (on.isEmpty()) {
                emptyMap()
            } else {
                tip.stack
                    .get(DataComponents.LORE)
                    ?.lines()
                    .orEmpty()
                    .mapNotNull { line -> enchants.color(line.coded, top())?.let { line.plain to it } }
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
            val game = own(tip.stack)
            return Read(
                tip.stack,
                colored,
                more.map(Theme::paint),
                without.chunked(3).mapIndexed { i, names ->
                    Theme.paint((if (i == 0) "§cMissing: §7" else "§7") + names.joinToString(", "))
                },
                if (sources == "off") emptyList() else sources(tip, on).map(Theme::paint),
                game.keys,
                enchants.twice(game, tip.stack.lore),
            )
        }

        fun lay(tip: Tooltip, read: Read, hasShift: Boolean) {
            read.from = tip.lines.toList()
            read.hadShift = hasShift
            val isShort = compact && !hasShift
            val game = Minecraft.getInstance()
            val widest = minOf(if (isShort) SHORT_WIDTH else WIDEST, game.window.guiScaledWidth - EDGES)
            val given = tip.lines.associateBy { it.coded }
            // The level of enchants is a colour only on an item that has some; a menu can speak of them too.
            val hasEnchants = read.colored.isNotEmpty()
            var lines = Compact.once(tip.lines.map { it.coded }, read.twice)
            if (isShort) {
                lines = Compact.of(lines, enchants.takeIf { hasEnchants }, read.game - read.twice) {
                    game.font.width(it.replace(CODE, "")) <= widest
                }
            }
            // A line that did not change keeps what a code cannot say.
            val texts = lines.map { given[it] ?: Theme.paint(it) }
            read.laid = buildList {
                for (line in if (layout == "columns") TwoColumns.lay(texts, widest) else texts) {
                    val coded = when {
                        !colors -> null
                        isShort && hasEnchants -> read.colored[line.plain] ?: enchants.color(line.coded, top())
                        else -> read.colored[line.plain]
                    }
                    if (coded == null) {
                        wrap(line, widest).mapTo(this) { Line(it) }
                    } else {
                        add(Line(Theme.paint(coded), coded.takeIf { Chroma.CODE in it }))
                    }
                }
                val below = buildList {
                    if (sources == "always" || (sources == "shift" && hasShift)) addAll(read.sources)
                    addAll(read.more)
                    if (missing && hasShift) addAll(read.missing)
                }
                below.flatMap { wrap(it, widest) }.mapTo(this) { Line(it) }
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

    /** The lines of the game for the enchantments of [stack], each with the id. Hypixel leaves them on its items. */
    private fun own(stack: ItemStack): Map<String, String> {
        if (stack.get(DataComponents.TOOLTIP_DISPLAY)?.shows(DataComponents.ENCHANTMENTS) == false) return emptyMap()
        return stack
            .get(DataComponents.ENCHANTMENTS)
            ?.entrySet()
            .orEmpty()
            .associate { (enchant, level) ->
                val id = enchant.unwrapKey().map { it.identifier().path }.orElse("")
                Enchantment.getFullname(enchant, level).plain to id
            }
    }

    private fun wrap(line: Component, width: Int): List<Component> {
        val font = Minecraft.getInstance().font
        if (font.width(line) <= width) return listOf(line)
        return font.splitter.splitLines(line, width, Style.EMPTY).map { part ->
            Component.empty().also { out ->
                part.visit(
                    { style, text ->
                        out.append(Component.literal(text).withStyle(style))
                        Optional.empty<Unit>()
                    },
                    Style.EMPTY,
                )
            }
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
        /** In pixels of the tooltip. Nearly all lines of Hypixel fit in the first; broken again they look torn. */
        const val SHORT_WIDTH = 260
        const val WIDEST = 320

        /** What the frame of the tooltip needs of the screen. */
        const val EDGES = 24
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
