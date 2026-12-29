package dev.omega24.geode.module.menu

import dev.omega24.geode.data.Values
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Icons
import dev.omega24.geode.game.OwnArt
import dev.omega24.geode.game.Stock
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Parts
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.around
import dev.omega24.geode.hud.back
import dev.omega24.geode.hud.row

/** The one short line on a button, out of the long text of the item. */
object Notes {
    private val AVERAGE by Values.pattern("items.skill_average")
    private val OF = Regex("""([\d,.]+k?/[\d,.]+k?(?: XP)?)""")
    private val NEXT by Values.pattern("items.next_event")

    private fun after(lore: List<String>, start: String) =
        lore.firstNotNullOfOrNull { line -> line.trim().takeIf { it.startsWith(start) } }?.removePrefix(start)?.trim()

    fun of(name: String, lore: List<String>): String? = when (name) {
        "Stats & Equipment" -> stats(lore).firstOrNull { it.first == "Health" }?.let { "Health ${it.second}" }
        "Your Skills" -> lore.firstNotNullOfOrNull { AVERAGE.find(it) }?.let { "average ${it.groupValues[1]}" }
        "SkyBlock Leveling" -> lore.firstNotNullOfOrNull { OF.find(it.trim()) }?.value
        "Collections", "Recipe Book" -> lore.firstNotNullOfOrNull { OF.find(it.trim()) }?.value
        "Pets" -> after(lore, "Selected pet:")
        "Personal Bank" -> after(lore, "Interest in:")?.let { "interest in ${it.lowercase()}" }
        "Profile Management" -> after(lore, "Playing on:")
        "Fast Travel" -> if (lore.any { "Right-click to warp home" in it }) "right-click: home" else null
        "Booster Cookie" -> cookie(lore)
        "Calendar and Events" -> event(lore)?.let { (name, time) -> "§6$time §7$name" }
        else -> null
    }

    private val STAT = Regex("""^\W*([A-Z][A-Za-z ]+?) ([\d,.]+%?)$""")

    /** `Crit Damage` and `489%`, as the button for your stats has them. */
    fun stats(lore: List<String>) = lore.mapNotNull { line ->
        STAT.find(line.trim())?.destructured?.let { (name, value) -> name to value.replace(TINY, "$1") }
    }

    /** What no one reads behind a number of three digits. */
    private val TINY = Regex("""^([\d,]{3,})\.\d+""")

    private fun cookie(lore: List<String>): String? {
        after(lore, "Duration:")?.let { return "§a$it" }
        return after(lore, "Status:")?.let { if (it.startsWith("Not")) "§cnot active" else "§a${it.lowercase()}" }
    }

    /** What comes next in the calendar, and in how long. */
    fun event(lore: List<String>): Pair<String, String>? {
        val name = lore.firstNotNullOfOrNull { NEXT.find(it.trim()) }?.groupValues?.get(1) ?: return null
        // Seconds would stand still on the button.
        val time = after(lore, "Starting in:")
            ?.split(' ')
            ?.take(2)
            ?.joinToString(" ")
            .orEmpty()
        return name to time
    }
}

/** A button of the page. [slot] is its name in the menu; without it [command] opens the page. */
class Button(val title: String, val slot: String, val command: String) {
    val picture = ItemPicture()
}

/** The menu of slot 9 with the line that matters on each button. How they stand is up to the page. */
abstract class SkyMenu(screen: GeodeMenu, protected val found: Map<String, Int>) : Plan(screen) {
    /** How a button looks: a card with a picture and two lines, one line, or a picture with its name below. */
    protected enum class Look { CARD, LINE, SIGN }

    protected class Place(val entry: Button, val look: Look, val x: Int, val y: Int, val width: Int, val height: Int) {
        val tile = Tile(x, y, x, y, width, height)
    }

    protected abstract val spots: List<Place>

    // The pictures are ours, and they stand where the page wants them.
    override val isWhole get() = true
    override val buttons = (0 until screen.size).filter { slot ->
        val stack = screen.stack(slot)
        !stack.isEmpty && slot !in found.values && !GeodeMenu.isFiller(stack) && stack.plainName != "Close"
    }
    private val profile = note("Profile Management")
    private val lore = found["SkyBlock Leveling"]?.let { screen.stack(it).lore }.orEmpty()
    private val level = lore.firstNotNullOfOrNull { LEVEL.find(it) }?.groupValues?.get(1)

    /** Such as `22/100 XP`. */
    private val way = note("SkyBlock Leveling")
    private val share = way?.let { WAY.find(it) }?.destructured?.let { (now, next) ->
        (now.replace(",", "").toFloat() / next.replace(",", "").toFloat()).coerceIn(0f, 1f)
    }

    // Here and not in the button, which stays when you choose other pictures.
    private val icons = ALL.associateWith { Icons.of(it.command) }
    private val notes = ALL.associateWith { entry -> note(entry.slot) ?: own(entry) }

    protected fun lore(slot: String) = found[slot]?.let { screen.stack(it).lore }.orEmpty()

    private fun note(slot: String) = found[slot]?.let { Notes.of(slot, screen.stack(it).lore) }

    override fun place(move: (Int, Int, Int) -> Unit) = spots.forEach { spot ->
        found[spot.entry.slot]?.let {
            tiles += spot.tile
            move(it, spot.x, spot.y)
        }
    }

    protected fun Canvas.head() {
        graphics.around(hole) { back(width, height) }
        at(PAD.toFloat(), PAD.toFloat(), 2f) { text("SkyBlock", 0, 0) }
        val right = width - PAD
        if (profile != null) textRight(profile, right, PAD - 1, Theme.quiet)
        if (level == null) return
        meter(right - METER, PAD + 14, METER, share ?: 0f, Theme.aqua, thick = 3)
        textRight("Level $level", right - METER - 5, PAD + 10, Theme.aqua)
        if (way != null) small(way, right - METER, PAD + 6, METER)
    }

    protected fun Canvas.buttons() = spots.forEach { draw(it) }

    protected fun picture(entry: Button) = icons.getValue(entry).takeIf { found[entry.slot] == null || OwnArt.has(it) }
        ?: screen.stack(found.getValue(entry.slot))

    private fun Canvas.draw(spot: Place) {
        val entry = spot.entry
        val isMissing = entry.slot.isNotEmpty() && entry.slot !in found
        val isOver = !isMissing && screen.isOver(spot.tile)
        val color = if (isMissing) Theme.dark else Theme.text
        val note = notes[entry]
        at(spot.x.toFloat(), spot.y.toFloat()) {
            row(spot.width, spot.height, isOver)
            when (spot.look) {
                Look.CARD -> {
                    entry.picture.draw(graphics, picture(entry), 5, 5)
                    fitted(entry.title, 25, if (note == null) 9 else 4, spot.width - 28, color)
                    if (note != null) small(Theme.paint("§7$note"), 25, 15, spot.width - 28)
                }

                Look.LINE -> {
                    entry.picture.draw(graphics, picture(entry), 1, (spot.height - 16) / 2)
                    val name = font.width(entry.title)
                    fitted(entry.title, 20, (spot.height - 8) / 2, spot.width - 23, color)
                    val room = spot.width - 26 - name
                    if (note != null && room > 12) {
                        val text = Theme.paint("§7$note")
                        val scale = Parts.small(guiScale)
                        // Half a word says less than nothing.
                        if (font.width(text) * scale <= room) {
                            small(
                                text,
                                spot.width - 4 - (font.width(text) * scale).toInt(),
                                (spot.height - 6) / 2,
                                room,
                            )
                        }
                    }
                }

                Look.SIGN -> {
                    entry.picture.draw(graphics, picture(entry), (spot.width - 16) / 2, 2)
                    small(entry.title, 1, spot.height - 8, spot.width - 2, if (isOver) Theme.text else color, true)
                }
            }
        }
        if (entry.slot.isEmpty()) {
            screen.spot(screen.left + spot.x, screen.top + spot.y, spot.width, spot.height) {
                Chats.send(entry.command)
            }
        }
    }

    /** For pages that the menu of Hypixel does not have. */
    private fun own(entry: Button): String? = when (entry.command) {
        "/storage" -> {
            val pages = Stock.shelves.filter { it.at == null }
            if (pages.isEmpty()) null else "${pages.sumOf { it.free }} free"
        }

        else -> {
            null
        }
    }

    companion object {
        const val PAD = 8
        private const val METER = 74

        /** With fewer than these the menu is not the one that we know. */
        private const val LEAST = 8
        private val LEVEL by Values.pattern("items.skyblock_level")
        private val WAY = Regex("""([\d,.]+)/([\d,.]+)""")

        val STATS = Button("Stats", "Stats & Equipment", "/stats")
        val TRAVEL = Button("Fast travel", "Fast Travel", "/warp")
        val YOU = listOf(
            Button("Skills", "Your Skills", "/skills"),
            Button("Leveling", "SkyBlock Leveling", "/levels"),
            Button("HotM", "", "/hotm"),
            Button("HotF", "", "/hotf"),
        )
        val ITEMS = listOf(
            Button("Storage", "", "/storage"),
            Button("Bags", "Your Bags", "/bags"),
            Button("Pets", "Pets", "/pets"),
            Button("Loadouts", "Loadouts", "/loadouts"),
            Button("Crafting", "Crafting Table", "/craft"),
        )
        val PROGRESS = listOf(
            Button("Collections", "Collections", "/collection"),
            Button("Recipes", "Recipe Book", "/recipes"),
        )
        val MORE = listOf(
            Button("Quests", "Quests & Chapters", "/quests"),
            Button("Calendar", "Calendar and Events", "/calendar"),
            Button("Garden", "", "/desk"),
            Button("Bank", "Personal Bank", "/bank"),
            Button("Profiles", "Profile Management", "/profiles"),
            Button("Cookie", "Booster Cookie", "/boostercookie"),
            Button("Settings", "Settings", "/viewsettings"),
        )
        private val ALL = listOf(STATS, TRAVEL) + YOU + ITEMS + PROGRESS + MORE

        /** The page that you chose, and after it those for a smaller window. */
        fun of(screen: GeodeMenu, look: String): List<SkyMenu> {
            val names = ALL.map { it.slot }.filter(String::isNotEmpty).toSet()
            val found = (0 until screen.size)
                .associateBy { screen.stack(it).plainName }
                .filterKeys { it in names }
            if (found.size < LEAST) return emptyList()
            return when (look) {
                "you" -> listOf(SkyYou(screen, found), SkyList(screen, found))
                "map" -> listOf(SkyMap(screen, found), SkyList(screen, found))
                "list" -> listOf(SkyList(screen, found))
                else -> emptyList()
            }
        }
    }
}

/** All buttons as cards in four groups. */
class SkyList(screen: GeodeMenu, found: Map<String, Int>) : SkyMenu(screen, found) {
    private val groups = mapOf(
        "You" to listOf(STATS) + YOU,
        "Items" to ITEMS,
        "Progress" to PROGRESS + MORE.take(3),
        "Account" to listOf(TRAVEL) + MORE.drop(3),
    )
    override val width = 2 * PAD + 3 * PITCH + WIDTH
    override val height = TOP + 5 * ROW + PAD - 4
    override val spots = groups.values.flatMapIndexed { column, entries ->
        entries.mapIndexed { i, it -> Place(it, Look.CARD, PAD + column * PITCH, TOP + i * ROW, WIDTH, ROW - 4) }
    }

    override fun Canvas.draw() {
        head()
        groups.keys.forEachIndexed { i, title -> text(title, PAD + i * PITCH, TOP - 11, Theme.title) }
        buttons()
    }

    private companion object {
        const val TOP = 42
        const val WIDTH = 110
        const val PITCH = 114
        const val ROW = 30
    }
}
