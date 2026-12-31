package dev.omega24.geode.hud

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Setting
import dev.omega24.geode.core.Settings
import dev.omega24.geode.core.log
import dev.omega24.geode.game.Boards
import dev.omega24.geode.core.Rows as RowsKind

/**
 * What you choose for one part of the HUD. It stands in the Move HUD screen, and on the page of the module too, but for
 * where the part is: you drag it there.
 */
class Layout(private val settings: Settings, private val scope: Scope, private val part: HudPart) {
    private val prefix = if (part.name == scope.name) "" else part.name

    val card = if (part.hasCard) add("card", "Dark card behind the text", true, Kind.Switch) else null
    val size = add("size", "Size", "normal", SIZES)

    /** How it gives way when there is no room. A kind with only one way has no choice. */
    val way: Setting<String>? = part.kind.ways.takeIf { it.size > 1 && part.hasForms }?.let { ways ->
        add("way", "When there is no room", ways.first().word, Kind.Choice(ways.map(Way::word)))
    }
    val least: Setting<String>? =
        if (part.kind.shrinks) add("least", "Smallest size", "small", Kind.Choice(listOf("small", "size"))) else null
    val canShrink get() = least?.value == "small"

    /** Only what stands in a column can go to the other one. */
    val column: Setting<String>? = COLUMNS[part.home]?.let {
        add("column", "Column", it, Kind.Choice(listOf("left", "right")))
    }

    /** The place in its column, or -1 for where Geode puts it. */
    val row: Setting<Int> = add("row", "Place in the column, from the top", -1, Kind.Number(-1..30))

    /** Where you put it on the screen, as [Place] writes it; empty while it stands in its column. */
    val place: Setting<String> = add("place", "Place on the screen, empty for its column", "", Kind.Text)
    private var read = "" to null as Place?
    val free: Place? get() {
        val text = place.value
        if (text != read.first) {
            read = text to Place.read(text)
            if (read.second == null && text.isNotEmpty()) log.warn("{} is no place: {}", place.key, text)
        }
        return read.second
    }
    val menus =
        if (part.hasMenuChoice) add("menus", "Stay while a menu is open", part.inMenus, Kind.Switch) else null

    /** Islands with commas between, or [NOWHERE]. */
    val hidden = add("hidden", "Islands where it is hidden", "", HIDDEN)

    init {
        // What the editor cannot change has no place in the settings either.
        if (part.home != Zone.STRIP && part.home != Zone.OVER) {
            for (setting in all - place - row) setting.group = "HUD: ${part.title}"
        }
    }

    val isHere: Boolean get() {
        val hidden = hidden.value
        return hidden.isEmpty() || (hidden != NOWHERE && Boards.place.island !in hiddenIn())
    }

    val all: List<Setting<*>> get() = listOfNotNull(card, size, way, least, column, row, place, menus, hidden)

    fun hiddenIn() = hidden.value
        .split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    internal fun zone(home: Zone, column: String? = this.column?.value): Zone =
        when (column) {
            null -> home
            COLUMNS[home] -> home
            "left" -> Zone.LEFT
            else -> Zone.NOTES
        }

    /** One screen pixel for each game pixel more or less, so everything stays sharp. */
    fun scale(guiScale: Int) =
        when (size.value) {
            "small" -> (guiScale - 1).coerceAtLeast(1).toFloat() / guiScale
            "large" -> (guiScale + 1).toFloat() / guiScale
            else -> 1f
        }

    private fun <T : Any> add(name: String, title: String, default: T, kind: Kind<T>): Setting<T> {
        val own = if (prefix.isEmpty()) name else prefix + name.replaceFirstChar(Char::uppercase)
        val setting = settings.add("${scope.name}.$own", title, default, kind) { Hud.changed(part) }
        setting.isLayout = true
        scope.onStop(setting::forget)
        return setting
    }

    companion object {
        const val NOWHERE = "everywhere"

        /** As the tab list calls them. */
        val ISLANDS = listOf(
            "Private Island",
            "Hub",
            "Garden",
            "Gold Mine",
            "Deep Caverns",
            "Dwarven Mines",
            "Crystal Hollows",
            "Mineshaft",
            "The Park",
            "Moonglade Marsh",
            "The Farming Islands",
            "Spider's Den",
            "The End",
            "Crimson Isle",
            "Kuudra",
            "Backwater Bayou",
            "The Rift",
            "Dungeon Hub",
            "Catacombs",
            "Dark Auction",
            "Jerry's Workshop",
        )
        private val SIZES = Kind.Choice(listOf("small", "normal", "large"))
        private val HIDDEN = RowsKind("Add an island", fits = { it == NOWHERE || it in ISLANDS })
        private val COLUMNS = mapOf(Zone.LEFT to "left", Zone.CORNER to "left", Zone.NOTES to "right")
    }
}
