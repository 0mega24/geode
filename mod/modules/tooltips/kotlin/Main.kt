package dev.omega24.geode.module.tooltips

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.MenuTips
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.game.Tooltip
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.hidden
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.enchantment.Enchantment
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Collections
import java.util.IdentityHashMap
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
        val on: Map<String, Int>,
        /** The lines that the game writes for its own enchantments. [twice] are those that stand in the lore as well. */
        val game: Set<String>,
        val twice: Set<String>,
        /** Ours, each for its section. */
        val whole: List<Block>,
        val shift: List<Block>,
    ) {
        /** Made again when the lines [from] the game, the keys or the window are other ones. */
        var card: Card? = null
        var make: ((List<FormattedCharSequence>) -> Card)? = null
        var others = emptyList<FormattedCharSequence>()
        var from: List<Component>? = null
        var state: State? = null

        /** What the tooltip has while the card is not drawn yet, and how to know it again. */
        var shown = emptyList<Component>()
        var texts: Set<FormattedCharSequence> = emptySet()
    }

    /** What a card depends on besides the item. */
    private data class State(
        val hasAlt: Boolean,
        val hasShift: Boolean,
        val guiScale: Int,
        val width: Int,
        val height: Int,
    )

    override fun Scope.start() {
        Look.carry(settings.all())?.let(settings::replace)
        var last: Read? = null
        // The item under the mouse can be the same one before and after you change a setting.
        val again: (Any) -> Unit = { last = null }

        fun part(choices: List<String>) = Kind.Choice(listOf(Look.DESIGN) + choices)
        val percents = part((100 downTo 50 step 5).map { "$it%" })
        val design by setting(
            "design",
            "Design",
            Look.DESIGNS.keys.first(),
            Kind.Choice(Look.DESIGNS.keys.toList()),
            again,
        )
        val layout by setting("layout", "Stats", Look.DESIGN, part(Look.STATS), again)
        val rarity by setting("rarity", "Rarity shown as", Look.DESIGN, part(Look.RARITY), again)
        val nameSize by setting("nameSize", "Size of the name", Look.DESIGN, percents, again)
        val size by setting("size", "Size of stats and titles", Look.DESIGN, percents, again)
        val enchantSize by setting(
            "enchantSize",
            "Size of enchants",
            Look.DESIGN,
            part(listOf("auto") + percents.choices.drop(1)),
            again,
        )
        val textSize by setting("textSize", "Size of descriptions", Look.DESIGN, percents, again)
        val scroll by setting("scroll", "Tall tooltips", Look.DESIGN, part(Look.SCROLL), again)
        val highest by setting("height", "Highest height", 75, Kind.Number(40..100, 5, "%"), again)
        val wholeKey by setting("wholeKey", "Key for the whole item", "key.keyboard.left.alt", Kind.Key, again)
        val hidden by setting("hidden", "Hidden until that key", View.HIDDEN.joinToString(), Kind.Text, again)
        val pictures by switch("items", "Gems and parts as items with that key", changed = again)
        val adviceKey by setting("adviceKey", "Key for what you can do", "key.keyboard.left.shift", Kind.Key, again)
        val hint by switch("hint", "Name the keys at the bottom", changed = again)
        val sources by setting(
            "sources",
            "Where stats come from",
            "off",
            Kind.Choice(listOf("shift", "always", "off")),
            again,
        )
        val missing by switch("missing", "Missing enchants with Shift", changed = again)
        val growing by switch("growing", "Enchant progress with Shift", changed = again)
        val museum by switch("museum", "Missing in the museum with Shift", false, changed = again)
        val colors by switch("colors", "Colour enchants by level", changed = again)
        val chroma by switch("chroma", "Maxed enchants in all colours", changed = again)
        val quality by switch("quality", "Quality of dungeon items", changed = again)
        val date by switch("date", "The day you got it", changed = again)
        val color by switch("color", "Dye colour", changed = again)
        val id by switch("id", "SkyBlock id", false, changed = again)
        val wornSet by switch("wornSet", "Full set tooltip with Shift")
        val where by switch("where", "Where you have more of an item")
        MenuTips.own(this, { !wornSet || isDown(adviceKey) }, { where })
        val given = Museum()
        Menus.filled.listen { if (museum) given.see(it.slots) }

        /** The design with what you changed of it. */
        fun look(): Look {
            val of = Look.DESIGNS.getValue(design)

            fun size(chosen: String, kind: Size) = when (chosen) {
                Look.DESIGN -> of.sizes.getValue(kind)
                "auto" -> Look.AUTO
                else -> chosen.removeSuffix("%").toInt()
            }
            return Look(
                layout.takeIf { it != Look.DESIGN } ?: of.stats,
                rarity.takeIf { it != Look.DESIGN } ?: of.rarity,
                scroll.takeIf { it != Look.DESIGN } ?: of.scroll,
                mapOf(
                    Size.NAME to size(nameSize, Size.NAME),
                    Size.STATS to size(size, Size.STATS),
                    Size.ENCHANTS to size(enchantSize, Size.ENCHANTS),
                    Size.TEXT to size(textSize, Size.TEXT),
                ),
            )
        }

        fun paint(name: String) = if (colors) enchants.paint(name, Chroma.CODE.takeIf { chroma }) else name

        fun read(tip: Tooltip): Read {
            val data = tip.stack.hidden ?: CompoundTag()
            val on = data.getCompoundOrEmpty("enchantments").let { all ->
                all.keySet().associateWith { all.getIntOr(it, 0) }
            }
            val whole = buildList {
                if (quality) quality(data)?.let { add(Block(Section.METER, listOf(it))) }
                if (color && data.getStringOr("id", "") != "") {
                    tip.stack.get(DataComponents.DYED_COLOR)?.let {
                        add(Block(Section.METER, listOf("§7Colour §f#%06X".format(it.rgb() and 0xFFFFFF))))
                    }
                }
                if (id) data.getStringOr("id", "").ifEmpty { null }?.let { add(Block(Section.METER, listOf("§8$it"))) }
                if (sources == "always") sources(tip, on).ifEmpty { null }?.let { add(Block(Section.ADVICE, it)) }
                if (date) date(data)?.let { add(Block(Section.DATE, listOf("§7Since §f$it"), isApart = false)) }
            }
            val shift = buildList {
                if (museum) {
                    given.see(listOf(tip.stack))
                    if (given.isMissing(tip.stack)) add(Block(Section.YOURS, listOf("§7Not in your museum")))
                }
                if (sources == "shift") add(Block(Section.ADVICE, sources(tip, on)))
                if (growing) {
                    add(Block(Section.ADVICE, enchants.growing(on) { key -> data.getInt(key).orElse(null) }))
                }
                if (missing) {
                    val names = type(tip.stack)?.takeIf { on.isNotEmpty() }?.let {
                        enchants.missing(it, on.keys, tip.stack.lore)
                    }
                    if (!names.isNullOrEmpty()) {
                        add(Block(Section.ADVICE, listOf("§cMissing: §7" + names.joinToString(", "))))
                    }
                }
            }.filter { it.lines.isNotEmpty() }
            val game = own(tip.stack)
            return Read(tip.stack, on, game.keys, enchants.twice(game, tip.stack.lore), whole, shift)
        }

        fun lay(tip: Tooltip, read: Read, state: State) {
            read.from = tip.lines.toList()
            read.state = state
            val coded = tip.lines.map { Reader.clean(it.coded) }
            val data = read.stack.hidden ?: CompoundTag()
            val id = data.getStringOr("id", "")
            val item = Reader.read(
                Reader.once(coded, read.twice),
                enchants,
                read.game - read.twice,
                isItem = id.isNotEmpty(),
                isPet = id == "PET",
            )
            val look = look()
            val words = hidden.split(',').map(String::trim).toSet()
            // Without a sign for it the word has to stay.
            val away = words
                .minus(if (look.rarity == "off") setOf(Section.RARITY.word) else emptySet())
                // A book is about what its enchant does.
                .minus(if (id == "ENCHANTED_BOOK") setOf("enchants") else emptySet())
            val full = View.whole(place(item, read.whole), enchants, ::paint)
            val short = View.short(place(item, read.whole), away, enchants, ::paint)

            fun texts(lines: List<Line>) = View
                .text(lines)
                .joinToString("") { Reader.plain(it) }
                .filterNot(Char::isWhitespace)
            val hints = buildList {
                if (texts(full) != texts(short)) add("§f${keyName(wholeKey)}§8 all of it")
                if (read.shift.isNotEmpty()) add("§f${keyName(adviceKey)}§8 what you can do")
            }
            val all = if (state.hasShift) place(item, read.whole + read.shift) else place(item, read.whole)
            val lines = if (state.hasAlt) {
                View.whole(all, enchants, ::paint)
            } else {
                View
                    .short(all, away, enchants, ::paint)
            }
            val installed = Installed(data)

            fun picture(id: String?) =
                id?.takeIf { pictures && SkyItems.catalog?.items?.containsKey(it) == true }?.let(SkyItems::stack)
            val room = TallTooltip.room(state.height)
            val foot = if (hint && !state.hasAlt && !state.hasShift) hints.joinToString("   ") else ""
            val frame = Frame(
                look,
                state.guiScale,
                (Rarity.of(read.stack) ?: installed.tier)?.color,
                tip.lines.filter(::isSpecial).associateBy { Reader.clean(it.coded) },
                { picture(installed.part(it)) },
                { slots -> installed.gems(slots).map(::picture) },
                minOf(WIDEST * state.guiScale, (state.width - EDGES) * state.guiScale),
                (room - 2 * EDGE) * state.guiScale * highest / 100,
            )
            val card = Card(lines, foot, frame)
            read.card = card
            read.make = { Card(lines, foot, frame, it) }
            read.others = emptyList()
            read.shown = card.texts
            read.texts = card.texts.mapTo(Collections.newSetFromMap(IdentityHashMap())) { it.visualOrderText }
        }

        fun learn() = SkyItems.catalog?.let { enchants.learn(it.items.values) }
        learn()
        Theme.changed.listen(again)
        SkyItems.changed.listen {
            learn()
            again(it)
        }
        Menus.tooltip.listen { tip ->
            // Buttons of a menu are no items, and keep the look of the game.
            if (tip.stack.hidden
                    ?.getStringOr("id", "")
                    .isNullOrEmpty()
            ) {
                last = null
                return@listen
            }
            val read = last?.takeIf { it.stack === tip.stack } ?: read(tip).also { last = it }
            val window = Minecraft.getInstance().window
            val state = State(
                isDown(wholeKey),
                isDown(adviceKey),
                window.guiScale,
                window.guiScaledWidth,
                window.guiScaledHeight,
            )
            // Another mod may write a time that runs into the lines.
            if (read.from != tip.lines || read.state != state) lay(tip, read, state)
            tip.lines.clear()
            tip.lines += read.shown
        }
        TallTooltip.own(this, { look().sizes.getValue(Size.STATS) }, { look().scroll != "off" }) {
            graphics,
            texts,
            x,
            y,
            ->
            val read = last?.takeIf { read -> texts.any { it in read.texts } } ?: return@own false
            // shortcut: a mod that makes its lines anew in every frame has the card laid out in every frame too.
            val others = texts.filterNot { it in read.texts }
            if (others != read.others) {
                read.others = others
                read.card = read.make?.invoke(others)
            }
            read.card?.let { show(graphics, it, x, y, read.state) } != null
        }
    }

    private fun show(graphics: GuiGraphicsExtractor, card: Card, mouseX: Int, mouseY: Int, state: State?) {
        val window = Minecraft.getInstance().window
        val scale = window.guiScale
        val room = TallTooltip.room(window.guiScaledHeight)
        val right = (mouseX + BESIDE) * scale
        val x = if (right + card.width <= (window.guiScaledWidth - EDGE) * scale) {
            right
        } else {
            maxOf(EDGE * scale, (mouseX - BESIDE) * scale - card.width)
        }
        val least = EDGE * scale
        val y = ((mouseY - BESIDE) * scale).coerceIn(least, maxOf(least, (room - EDGE) * scale - card.height))
        // The server sends an item again while you read; the slot stays.
        // With another key it is another text, which starts at its top.
        val key = listOf(Menus.pointed ?: card.texts.firstOrNull()?.string, state?.hasAlt, state?.hasShift)
        val (at, most) = card.draw(graphics, x, y, key)
        TallTooltip.seen?.invoke(TallTooltip.Seen(y, y + card.height, room * scale, at, most, x..x + card.width))
    }

    /** Ours stand before the last lines of the item, and the date after them. */
    private fun place(item: List<Block>, ours: List<Block>): List<Block> {
        val last = item.indexOfFirst { it.section in BOTTOM }.let { if (it < 0) item.size else it }
        val (dates, others) = ours.partition { it.section == Section.DATE }
        return item.take(last) + others.sortedBy { it.section } + item.drop(last) + dates
    }

    /** Whether [key] is down; Shift and Alt are the same on both sides. */
    private fun isDown(key: String) = when {
        key.isEmpty() -> {
            false
        }

        key.endsWith(".shift") -> {
            Minecraft.getInstance().hasShiftDown()
        }

        key.endsWith(".alt") -> {
            Minecraft.getInstance().hasAltDown()
        }

        else -> {
            InputConstants.getKey(key).let {
                it.type == InputConstants.Type.KEYBOARD && InputConstants.isKeyDown(it.value)
            }
        }
    }

    private fun keyName(key: String) = when {
        key.endsWith(".shift") -> "Shift"
        key.endsWith(".alt") -> "Alt"
        else -> InputConstants.getKey(key).displayName.string
    }

    /** A `§` colour cannot say it: letters that flicker, or a bar out of crossed out spaces. */
    private fun isSpecial(line: Component): Boolean {
        var found = false
        line.visit(
            { style, _ ->
                found = found || style.isObfuscated || style.isStrikethrough
                Optional.empty<Unit>()
            },
            Style.EMPTY,
        )
        return found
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
            ?.removePrefix("SLAYER ")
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
        /** In pixels of the menus. */
        const val WIDEST = 200

        /** What stays free at the edges of the screen. */
        const val EDGES = 24
        const val EDGE = 4

        /** How far from the mouse. */
        const val BESIDE = 10
        val BOTTOM = setOf(Section.REFORGE, Section.SOULBOUND, Section.RARITY)
        val TYPE = Regex(
            """^(?:a )?(?:SHINY )?(?:VERY )?(?:COMMON|UNCOMMON|RARE|EPIC|LEGENDARY|MYTHIC|DIVINE|SPECIAL) (?:DUNGEON )?([A-Z ]+?)(?: a)?$""",
        )
        val FLOORS =
            listOf("the Entrance", "F1", "F2", "F3", "F4 or M1", "F5 or M2", "F6 or M3", "F7 or M4", "M5", "M6", "M7")
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
        val OLD_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d/yy h:mm a", Locale.ENGLISH)
    }
}
