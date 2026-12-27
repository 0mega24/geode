package dev.omega24.geode.module.menu

import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Stock
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Theme
import net.minecraft.locale.Language
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.math.max
import kotlin.math.roundToInt

/** The one short line on a button, out of the long text of the item. */
object Notes {
    private val AVERAGE = Regex("""([\d.]+) Skill Avg""")
    private val OF = Regex("""([\d,.]+k?/[\d,.]+k?(?: XP)?)""")
    private val NEXT = Regex("""^Next Event: (?:\d+\w\w )?(.+)""")

    private fun after(lore: List<String>, start: String) =
        lore.firstNotNullOfOrNull { line -> line.trim().takeIf { it.startsWith(start) } }?.removePrefix(start)?.trim()

    fun of(name: String, lore: List<String>): String? = when (name) {
        "Stats & Equipment" -> lore.firstOrNull { "Health " in it }?.let { "Health " + it.substringAfter("Health ") }
        "Your Skills" -> lore.firstNotNullOfOrNull { AVERAGE.find(it) }?.let { "average ${it.groupValues[1]}" }
        "SkyBlock Leveling" -> lore.firstNotNullOfOrNull { OF.find(it.trim()) }?.value
        "Collections", "Recipe Book" -> lore.firstNotNullOfOrNull { OF.find(it.trim()) }?.value
        "Pets" -> after(lore, "Selected pet:")
        "Personal Bank" -> after(lore, "Interest in:")?.let { "interest in ${it.lowercase()}" }
        "Profile Management" -> after(lore, "Playing on:")
        "Fast Travel" -> if (lore.any { "Right-click to warp home" in it }) "right-click: home" else null
        "Booster Cookie" -> cookie(lore)
        "Calendar and Events" -> event(lore)
        else -> null
    }

    private fun cookie(lore: List<String>): String? {
        after(lore, "Duration:")?.let { return "§a$it" }
        return after(lore, "Status:")?.let { if (it.startsWith("Not")) "§cnot active" else "§a${it.lowercase()}" }
    }

    private fun event(lore: List<String>): String? {
        val name = lore.firstNotNullOfOrNull { NEXT.find(it.trim()) }?.groupValues?.get(1) ?: return null
        // Seconds would stand still on the button.
        val time = after(lore, "Starting in:")
            ?.split(' ')
            ?.take(2)
            ?.joinToString(" ")
            .orEmpty()
        return "§6$time §7$name"
    }
}

/** The menu of slot 9 as a page: the same buttons in groups, each with the line that matters. */
class SkyMenu private constructor(screen: GeodeMenu, private val found: Map<String, Int>) : Plan(screen) {
    /** [slot] is the name of the button in the menu; without it [command] opens the page. */
    private class Entry(val title: String, val slot: String = "", val command: String = "", icon: () -> ItemStack) {
        val icon by lazy(icon)
        val picture = ItemPicture()
    }

    private val others = (0 until screen.size).filter { slot ->
        val stack = screen.stack(slot)
        !stack.isEmpty && slot !in found.values && !GeodeMenu.isFiller(stack) && stack.plainName != "Close"
    }
    private val level = found["SkyBlock Leveling"]?.let { slot ->
        screen
            .stack(slot)
            .lore
            .firstNotNullOfOrNull { LEVEL.find(it) }
            ?.groupValues
            ?.get(1)
    }
    private val profile = found["Profile Management"]?.let { Notes.of("Profile Management", screen.stack(it).lore) }
    private val notes = GROUPS.values.flatten().associateWith { entry ->
        val text = found[entry.slot]?.let { Notes.of(entry.slot, screen.stack(it).lore) } ?: own(entry)
        text?.let { Theme.paint("§7$it") }
    }

    override val width = 2 * PAD + 3 * PITCH + WIDTH
    override val height = TOP + 5 * ROW + PAD - 4 + if (others.isEmpty()) 0 else 22

    private fun each(run: (Entry, Tile) -> Unit) = GROUPS.values.forEachIndexed { column, entries ->
        entries.forEachIndexed { row, entry ->
            val x = PAD + column * PITCH
            val y = TOP + row * ROW
            run(entry, Tile(x + 5, y + 5, x, y, WIDTH, HEIGHT))
        }
    }

    override fun place(move: (Int, Int, Int) -> Unit) {
        each { entry, tile ->
            found[entry.slot]?.let {
                tiles += tile
                move(it, tile.iconX, tile.iconY)
            }
        }
        others.take(MOST).forEachIndexed { i, slot -> move(slot, PAD + 5 + i * 22, TOP + 5 * ROW + 2) }
    }

    override fun Canvas.draw() {
        tile(width, height, Theme.panel)
        at(PAD.toFloat(), PAD.toFloat(), 2f) { text("SkyBlock", 0, 0) }
        val right = listOfNotNull(level?.let { "§blevel $it" }, profile?.let { "§7$it" }).joinToString("  ")
        textRight(Theme.paint(right), width - PAD, PAD + 5)
        GROUPS.keys.forEachIndexed { i, title -> text(title, PAD + i * PITCH, TOP - 11, Theme.title) }
        each { entry, tile -> draw(entry, tile) }
    }

    private fun Canvas.draw(entry: Entry, tile: Tile) {
        val isMissing = entry.slot.isNotEmpty() && entry.slot !in found
        val isOver = !isMissing && screen.isOver(tile)
        at(tile.x.toFloat(), tile.y.toFloat()) {
            tile(
                WIDTH,
                HEIGHT,
                if (isOver) Theme.cardEdge else Theme.slot,
                if (isOver) Theme.selectedTop else Theme.cardEdge,
                cut = 1,
            )
            if (entry.slot.isEmpty()) entry.picture.draw(graphics, entry.icon, 5, 5)
            val note = notes[entry]
            text(entry.title, 25, if (note == null) 9 else 4, if (isMissing) Theme.dark else Theme.text)
            if (note != null) {
                val scale = max(1, (guiScale * 0.75f).roundToInt()) / guiScale.toFloat()
                val room = ((WIDTH - 28) / scale).toInt()
                val line = if (font.width(note) <= room) note.visualOrderText else cut(note, room)
                at(25f, 15f, scale) { text(line, 0, 0, Theme.quiet) }
            }
        }
        if (entry.command.isNotEmpty()) {
            screen.spot(screen.left + tile.x, screen.top + tile.y, WIDTH, HEIGHT) { Chats.send(entry.command) }
        }
    }

    private fun Canvas.cut(text: Component, room: Int) =
        Language
            .getInstance()
            .getVisualOrder(font.substrByWidth(text, room))

    /** For pages that the menu of Hypixel does not have. */
    private fun own(entry: Entry): String? = when (entry.command) {
        "/storage" -> {
            val pages = Stock.shelves.filter { it.at == null }
            if (pages.isEmpty()) null else "${pages.sumOf { it.free }} slots free"
        }

        else -> {
            null
        }
    }

    companion object {
        private const val PAD = 8
        private const val TOP = 42
        private const val WIDTH = 110
        private const val HEIGHT = 26
        private const val PITCH = 114
        private const val ROW = 30
        private const val MOST = 18

        /** With fewer than these the menu is not the one that we know. */
        private const val LEAST = 8
        private val LEVEL = Regex("""Your SkyBlock Level: \[(\d+)]""")

        // shortcut: the game's own items for the pages without a slot, until the user has drawn the icons.
        private val GROUPS = linkedMapOf(
            "You" to listOf(
                entry("Stats, equipment", "Stats & Equipment"),
                entry("Skills", "Your Skills"),
                entry("Leveling", "SkyBlock Leveling"),
                Entry("HotM", command = "/hotm") { ItemStack(Items.IRON_PICKAXE) },
                Entry("HotF", command = "/hotf") { ItemStack(Items.IRON_AXE) },
            ),
            "Items" to listOf(
                Entry("Storage", command = "/storage") { ItemStack(Items.ENDER_CHEST) },
                entry("Bags", "Your Bags"),
                entry("Pets", "Pets"),
                entry("Loadouts", "Loadouts"),
                entry("Crafting", "Crafting Table"),
            ),
            "Progress" to listOf(
                entry("Collections", "Collections"),
                entry("Recipe book", "Recipe Book"),
                entry("Quests", "Quests & Chapters"),
                entry("Calendar", "Calendar and Events"),
                Entry("Garden desk", command = "/desk") { ItemStack(Items.WHEAT) },
            ),
            "Account" to listOf(
                entry("Bank", "Personal Bank"),
                entry("Fast travel", "Fast Travel"),
                entry("Profiles", "Profile Management"),
                entry("Booster Cookie", "Booster Cookie"),
                entry("Settings", "Settings"),
            ),
        )

        private fun entry(title: String, slot: String) = Entry(title, slot) { ItemStack.EMPTY }

        fun of(screen: GeodeMenu): SkyMenu? {
            val names = GROUPS.values
                .flatten()
                .map { it.slot }
                .filter(String::isNotEmpty)
                .toSet()
            val found = (0 until screen.size)
                .associateBy { screen.stack(it).plainName }
                .filterKeys { it in names }
            return if (found.size < LEAST) null else SkyMenu(screen, found)
        }
    }
}
