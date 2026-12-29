package dev.omega24.geode.module.tooltips

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Setting
import dev.omega24.geode.core.log
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.MenuTips
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.game.Tooltip
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.hidden
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plain
import dev.omega24.geode.game.styled
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemLore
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
        val item: Item,
        /** Ours, each for its section. */
        val whole: List<Block> = emptyList(),
        val shift: List<Block> = emptyList(),
        val isButton: Boolean = false,
    ) {
        /** Made again when the lines [from] the game, the keys or the window are other ones. */
        var card: Card? = null
        var make: ((List<FormattedCharSequence>) -> Card)? = null
        var others = emptyList<Component>()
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
        Look.carry(settings.all())?.let {
            if (!settings.replace(it)) log.warn("The settings of the old tooltips do not fit and are not carried over")
        }
        var last: Read? = null
        var isWarm = false
        // The item under the mouse can be the same one before and after you change a setting.
        val again: (Any) -> Unit = { last = null }

        fun part(choices: List<String>) = Kind.Choice(listOf(Look.DESIGN) + choices)
        val percents = part((100 downTo 50 step 5).map { "$it%" })
        val whens = linkedMapOf<Area, Setting<String>>()

        fun shows(vararg areas: Area) = areas.forEach {
            whens[it] = setting(it.id, it.title, it.start.title, Kind.Choice(When.TITLES), again)
        }

        group("Card")
        val design by setting(
            "design",
            "Design",
            Look.DESIGNS.keys.first(),
            Kind.Choice(Look.DESIGNS.keys.toList()),
            again,
        )
        val rarity by setting("rarity", "Rarity shown as", Look.DESIGN, part(Look.RARITY), again)
        val shines by switch("shines", "Mythic and up shine", changed = again)
        val nameSize by setting("nameSize", "Size of the name", Look.DESIGN, percents, again)
        val size by setting("size", "Size of stats and titles", Look.DESIGN, percents, again)
        val textSize by setting("textSize", "Size of descriptions", Look.DESIGN, percents, again)
        val least by setting("narrowest", "Smallest width", 100, Kind.Number(80..200, 10, " px"), again)
        val most by setting("widest", "Largest width", 200, Kind.Number(100..300, 10, " px"), again)
        val highest by setting("height", "Highest height", 75, Kind.Number(40..100, 5, "%"), again)
        val scroll by setting("scroll", "Tall tooltips", Look.DESIGN, part(Look.SCROLL), again)
        val buttons by switch("buttons", "Buttons in our style", changed = again)

        group("Keys")
        val wholeKey by setting("wholeKey", "Key for the whole item", "key.keyboard.left.alt", Kind.Key, again)
        val adviceKey by setting("adviceKey", "Key for what you can do", "key.keyboard.left.shift", Kind.Key, again)
        val hint by switch("hint", "Name the keys", false, changed = again)
        val wornSet by switch("wornSet", "Full set with Shift")
        val where by switch("where", "Where you have it")

        group("Order")
        val places = Kind.Order(Area.ORDER.associate { it.id to it.title })
        val order by setting("order", "Without Alt", places.items.keys.toList(), places, again)
        val altOrder by setting("altOrder", "With Alt", places.items.keys.toList(), places, again)

        group("Head")
        val hasItem by switch("picture", "Picture of the item", changed = again)
        val itemSize by setting("pictureSize", "Size of the picture", 100, Kind.Number(50..200, 25, "%"), again)
        val stars by switch("stars", "Stars", changed = again)
        val dyeColors by switch("dyeColors", "Dye in its colours", changed = again)
        val petLevel by switch("petLevel", "Real level of a pet", changed = again)
        shows(Area.LOOK, Area.NOTE)
        val line by setting("line", "Line under the head", Look.LINE.first(), Kind.Choice(Look.LINE), again)
        shows(Area.TIER)

        group("Stats")
        shows(Area.STATS)
        val layout by setting("layout", "Style without Alt", Look.DESIGN, part(Look.STATS), again)
        val altLayout by setting("altLayout", "Style with Alt", Way.ALT.stats, Kind.Choice(Look.STATS), again)
        val brackets by setting("brackets", "Values in brackets", Look.NAMED, Kind.Choice(Look.BRACKETS), again)
        val gaps by switch("dots", "Dots in gaps", changed = again)
        val columns by setting("columns", "Most beside each other", 4, Kind.Number(1..6), again)
        val sources by setting(
            "sources",
            "Where stats come from",
            "off",
            Kind.Choice(listOf("shift", "always", "off")),
            again,
        )

        group("Gems and boosters")
        shows(Area.BOOSTERS, Area.GEMS)
        val boosterStyle by setting(
            "boosterStyle",
            "Boosters without Alt",
            Look.NUMBERS,
            Kind.Choice(listOf(Look.NUMBERS, "slots")),
            again,
        )
        val shortItems by switch("shortItems", "Items without Alt", false, changed = again)
        val altItems by switch("altItems", "Items with Alt", changed = again)
        val locked by switch("locked", "Locked slots", changed = again)
        val open by switch("open", "Mark empty slots", changed = again)
        val gemStats by switch("gemStats", "What a gem gives", changed = again)

        group("Enchants")
        shows(Area.ENCHANTS)
        val enchantTexts by switch("enchantTexts", "Texts without Alt", false, changed = again)
        val altEnchantTexts by switch("altEnchantTexts", "Texts with Alt", changed = again)
        val enchantSize by setting(
            "enchantSize",
            "Size of enchants",
            Look.DESIGN,
            part(listOf("auto") + percents.choices.drop(1)),
            again,
        )
        val colors by switch("colors", "Colour by level", changed = again)
        val chroma by switch("chroma", "Rainbow at the top", changed = again)

        group("Texts")
        shows(Area.TEXT, Area.NEEDS, Area.CLICKS, Area.LIMIT, Area.COST)
        val signs by switch("signs", "Signs of stats", changed = again)
        val told by switch("told", "Year and source", changed = again)

        group("Installed parts")
        shows(Area.PARTS)
        val partTexts by switch("partTexts", "In full without Alt", false, changed = again)
        val partItems by switch("partItems", "Boxes with pictures", changed = again)
        shows(Area.HELP)

        group("Counters and levels")
        shows(Area.COUNTERS)
        val bars by switch("bars", "Bars", changed = again)
        val gives by switch("gives", "What it gives", changed = again)
        val quality by switch("quality", "Dungeon quality", changed = again)
        val color by switch("color", "Dye colour with Alt", changed = again)
        val id by switch("id", "SkyBlock id", false, changed = again)

        group("Abilities and bonuses")
        shows(Area.ABILITIES)
        val abilityTexts by switch("abilityTexts", "Ability texts always", changed = again)
        val costs by setting(
            "costs",
            "Cost and cooldown",
            Look.RIGHT,
            Kind.Choice(listOf(Look.RIGHT, "below")),
            again,
        )
        val click by setting("click", "How you use it", When.ALT.title, Kind.Choice(When.TITLES), again)
        shows(Area.BONUSES)
        val bonusTexts by switch("bonusTexts", "Bonus texts always", changed = again)

        group("What you can do, with Shift")
        val missing by switch("missingEnchants", "Missing enchants", changed = again)
        val growing by switch("growing", "Enchant progress", changed = again)
        val boosters by switch("missingBoosters", "Missing boosters", changed = again)
        val museum by switch("museum", "Not in the museum", false, changed = again)

        group("Foot")
        shows(Area.REFORGE, Area.SOULBOUND, Area.FOOT)
        val calm by switch("calm", "Small without Alt", changed = again)
        shows(Area.DATE)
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
                of.stats,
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

        /** The setting of each section, for the view with Alt or for the others. */
        fun away(isShown: (When) -> Boolean) = whens.filterValues { !isShown(When.of(it.value)) }.keys

        fun order(ids: List<String>) = ids.map { id -> Area.entries.first { it.id == id } }

        fun choices(): Choices {
            val look = look()
            val stats = layout.takeIf { it != Look.DESIGN } ?: look.stats
            return Choices(
                look,
                Way(
                    order(order),
                    away { it == When.ALWAYS },
                    stats,
                    hasBrackets = brackets == Look.NAMED && stats == "list",
                    stars,
                    shortItems,
                    locked,
                    open,
                    hasNumbers = boosterStyle == Look.NUMBERS,
                    enchantTexts,
                    abilityTexts,
                    bonusTexts,
                    isCostRight = costs == Look.RIGHT,
                    hasClicks = click == When.ALWAYS.title,
                    partTexts,
                    gives,
                    calm,
                    signs,
                ),
                Way.ALT.copy(
                    order = order(altOrder),
                    away = away { it != When.NEVER },
                    stats = altLayout,
                    hasBrackets = brackets != When.NEVER.title && altLayout == "list",
                    hasStars = stars,
                    hasLocked = locked,
                    hasOpen = open,
                    hasTexts = altEnchantTexts,
                    hasClicks = click != When.NEVER.title,
                ),
                colors,
                chroma,
                petLevel,
                gemStats,
                dyeColors,
                growing,
                missing,
                boosters,
                told,
            )
        }
        val writer = Writer(enchants) { SkyItems.catalog }

        fun read(tip: Tooltip): Read {
            val data = tip.stack.hidden ?: CompoundTag()
            val game = own(tip.stack)
            val coded = tip.lines.map { Reader.clean(it.coded) }
            val item = Item(coded, data, game.keys, enchants.twice(game, tip.stack.lore))
            val on = item.enchants
            val whole = buildList {
                if (quality) quality(data)?.let { add(Block(Section.METER, listOf(it))) }
                if (color && data.getStringOr("id", "") != "") {
                    tip.stack.get(DataComponents.DYED_COLOR)?.let {
                        add(Block(Section.METER, listOf("§7Colour §f#%06X".format(it.rgb() and 0xFFFFFF))))
                    }
                }
                if (id) data.getStringOr("id", "").ifEmpty { null }?.let { add(Block(Section.METER, listOf("§8$it"))) }
                if (sources == "always") sources(tip, on).ifEmpty { null }?.let { add(Block(Section.ADVICE, it)) }
                date(data)?.let { add(Block(Section.DATE, listOf("§7Since §f$it"), isApart = false)) }
            }
            val shift = buildList {
                if (museum) {
                    given.see(listOf(tip.stack))
                    if (given.isMissing(tip.stack)) add(Block(Section.YOURS, listOf("§7Not in your museum")))
                }
                if (sources == "shift") add(Block(Section.ADVICE, sources(tip, on)))
                addAll(writer.advice(Item(listOf("") + tip.stack.lore, data), choices()))
            }.filter { it.lines.isNotEmpty() }
            return Read(tip.stack, item, whole, shift)
        }

        fun lay(tip: Tooltip, read: Read, state: State) {
            read.from = tip.lines.toList()
            read.state = state
            val item = Item(tip.lines.map { Reader.clean(it.coded) }, read.item.data, read.item.games, read.item.twice)
            val choices = choices()
            val look = choices.look
            val plain = if (read.isButton) {
                View.button(tip.lines.map { it.styled }).let { Writer.Written(it, it, null, Chroma.ALL) }
            } else {
                writer.write(item, choices, read.whole)
            }
            val written = if (state.hasShift) {
                writer.write(item, choices, read.whole + read.shift, isAdvice = true)
            } else {
                plain
            }

            fun texts(lines: List<Line>) = View
                .text(lines)
                .joinToString("") { Reader.plain(it) }
                .filterNot(Char::isWhitespace)
            val hints = buildList {
                if (!hint || state.hasAlt || state.hasShift) return@buildList
                if (texts(plain.whole) != texts(plain.short)) add("§f${keyName(wholeKey)}§8 all of it")
                if (read.shift.isNotEmpty()) add("§f${keyName(adviceKey)}§8 what you can do")
            }
            val lines = if (state.hasAlt) written.whole else written.short
            val installed = Installed(item.data)

            fun thing(id: String?) = id
                ?.let { SkyItems.catalog?.items?.get(it) }
                ?.let { Thing(it.rarity) { SkyItems.stack(it.id) } }
            val room = TallTooltip.room(state.height)
            val foot = hints.ifEmpty { null }?.joinToString("   ")
            val frame = Frame(
                look,
                state.guiScale,
                tip.lines.filter(::isSpecial).associateBy { Reader.clean(it.coded) },
                { part: String -> thing(installed.part(part)) }.takeIf { partItems },
                { slots -> installed.gems(slots).map { if (!state.hasAlt || altItems) thing(it) else null } },
                if (hasItem && !read.isButton) Thing { read.stack } else null,
                ITEM * state.guiScale * itemSize / 100,
                written.chroma,
                gaps,
                line,
                shines,
                bars || read.isButton,
                columns,
                least * state.guiScale,
                minOf(most, state.width - EDGES) * state.guiScale,
                (room - 2 * EDGE) * state.guiScale * highest / 100,
            )

            fun card(others: List<FormattedCharSequence>) = Card(
                Layout(lines, foot?.let(::Ink), frame, Minecraft.getInstance().font.splitter, others),
                frame,
                written.rarity,
            )
            val card = card(emptyList())
            read.card = card
            read.make = ::card
            read.others = emptyList()
            read.shown = card.texts
            read.texts = card.texts.mapTo(Collections.newSetFromMap(IdentityHashMap())) { it.visualOrderText }
        }

        /** The first card of all takes 30 ms: here it is one that nobody sees, while the world loads. */
        fun warm() {
            val item = SkyItems.catalog
                ?.items
                ?.values
                ?.maxByOrNull { it.lore.size } ?: return
            val stack = SkyItems.stack(item.id)
            val lore = stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()
            val tip = Tooltip(stack, (listOf(stack.hoverName) + lore).toMutableList())
            val window = Minecraft.getInstance().window
            val state = State(false, false, window.guiScale, window.guiScaledWidth, window.guiScaledHeight)
            lay(tip, read(tip), state)
            isWarm = true
        }
        Incoming.world.listen { if (it != null && !isWarm) warm() }

        fun learn() = SkyItems.catalog?.let { enchants.learn(it.items.values) }
        learn()
        Theme.changed.listen(again)
        SkyItems.changed.listen {
            learn()
            again(it)
        }
        Menus.tooltip.listen { tip ->
            val isButton = tip.stack.hidden
                ?.getStringOr("id", "")
                .isNullOrEmpty()
            // Glass between buttons has no name.
            if (isButton && (!buttons || tip.lines.isEmpty() || tip.lines[0].plain.isBlank())) {
                last = null
                return@listen
            }
            // Our patterns can not take a line without an end.
            if (last?.from != tip.lines && tip.lines.any { it.string.length > LONGEST }) {
                last = null
                return@listen
            }
            // The server sends it again and again.
            val read =
                last?.takeIf { it.stack === tip.stack || ItemStack.isSameItemSameComponents(it.stack, tip.stack) }
                    ?: (if (isButton) Read(tip.stack, Item(emptyList(), CompoundTag()), isButton = true) else read(tip))
                        .also { last = it }
            val window = Minecraft.getInstance().window
            val state = State(
                // No key changes a button.
                !isButton && isDown(wholeKey),
                !isButton && isDown(adviceKey),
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
            val read = last?.takeIf { read ->
                // The game has one empty text for all.
                texts.any { it in read.texts && it !== FormattedCharSequence.EMPTY } ||
                    (texts.isNotEmpty() && squeezed(texts[0]) == squeezed(read.shown[0].visualOrderText))
            } ?: return@own false
            var others = texts.filterNot { it in read.texts }
            // REI breaks long lines into rows of its own, which are still ours.
            if (texts.size - others.size < read.shown.size) {
                val ours = read.shown.joinToString("") { squeezed(it.visualOrderText) }
                others = others.filterNot { squeezed(it) in ours }
            }
            // A mod may make its lines anew in every frame.
            val said = others.map { Paint.text(it) }
            if (said != read.others) {
                read.others = said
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

    private fun squeezed(text: FormattedCharSequence) = buildString {
        text.accept { _, _, letter ->
            if (!Character.isWhitespace(letter)) appendCodePoint(letter)
            true
        }
    }

    /** Whether [key] is down; Shift and Alt are the same on both sides. */
    private fun isDown(key: String) = when {
        key.endsWith(".shift") -> Minecraft.getInstance().hasShiftDown()
        key.endsWith(".alt") -> Minecraft.getInstance().hasAltDown()
        else -> Incoming.isDown(key)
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
        /** What an item in a menu has, in pixels of the menus. */
        const val ITEM = 16

        /** The longest line of a real item has 56 letters. */
        const val LONGEST = 1000

        /** What stays free at the edges of the screen. */
        const val EDGES = 24
        const val EDGE = 4

        /** How far from the mouse. */
        const val BESIDE = 10
        val FLOORS =
            listOf("the Entrance", "F1", "F2", "F3", "F4 or M1", "F5 or M2", "F6 or M3", "F7 or M4", "M5", "M6", "M7")
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
        val OLD_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d/yy h:mm a", Locale.ENGLISH)
    }
}
