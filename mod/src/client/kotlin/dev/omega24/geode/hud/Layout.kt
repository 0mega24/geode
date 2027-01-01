package dev.omega24.geode.hud

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Setting
import dev.omega24.geode.core.Settings
import dev.omega24.geode.core.log
import dev.omega24.geode.game.Boards
import dev.omega24.geode.core.ListSetting as RowsKind

/**
 * What you choose for one part of the HUD. It stands in the Move HUD screen, and on the page of the module too, but for
 * where the part is: you drag it there.
 */
class Layout(private val settings: Settings, private val scope: Scope, private val part: HudPart) {
    private val prefix = if (part.name == scope.name) "" else part.name

    /** What covers the screen is itself what the others go away for. */
    private val traits = if (part.home == Zone.OVER) part.traits - Style.AWAY else part.traits
    private val looks: Looks = Looks(part.comes) { listOf(StyleLevel(::onIsland), own) + below }

    /** What the game draws looks as in the game, and not as our parts do. */
    private val below get() = if (part is GamePart) emptyList() else Style.below(part.kind)

    /** What the part has different on every island, and on some of them. */
    private val rows: List<Setting<String>> =
        traits.map { it.setting(scope, settings, scope.name, prefix, looks, ::restyle) }
    private val own: StyleLevel = Style.level(rows, prefix)
    private val islands = HashMap<String, List<Setting<String>>>()
    val look get() = looks.now()
    val card = of(Style.CARD)
    val size = checkNotNull(of(Style.SIZE))

    /** The rows that the Move HUD screen does not have beside the place, or where it says when the part shows. */
    val style get() = rows - (listOf(card, size) + Style.AWAY.map(::of)).filterNotNull().toSet()
    private val fold = Style
        .fold(scope, settings, "${scope.name}.${Style.name(prefix, "looks")}", "Look", rows, ::on)
        .also { it.isLayout = true }

    /** The row of [trait], when the part has that. */
    fun of(trait: Trait<*>) = rows.getOrNull(traits.indexOf(trait))

    /** How it gives way when there is no room. A kind with only one way has no choice. */
    val way: Setting<String>? = part.kind.ways.takeIf { it.size > 1 && part.hasForms }?.let { ways ->
        add("way", "When there is no room", ways.first().word, Kind.Choice(ways.map(ShrinkStep::word)))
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

    /** Where you put it on the screen, as [HudPosition] writes it; empty while it stands in its column. */
    val place: Setting<String> = add("place", "Place on the screen, empty for its column", "", Kind.Text)
    private var read = "" to null as HudPosition?
    val free: HudPosition? get() {
        val text = standing
        if (text != read.first) {
            read = text to HudPosition.read(text)
            if (read.second == null && text.isNotEmpty()) log.warn("{} is no place: {}", place.key, text)
        }
        return read.second
    }

    /** The places that it has on one island only, as far as somebody asked for them. Empty for the usual one. */
    private val places = HashMap<String, Setting<String>>()
    private var at: String? = null
    private var here: Setting<String>? = null

    /** The place of its own on this island, when it has one. */
    private val ownPlace: Setting<String>? get() {
        val island = Boards.place.island
        if (island != at) {
            at = island
            here = if (island.isNotEmpty() && settings.isFor(word(island))) placeOn(island) else places[island]
        }
        return here?.takeIf { it.value.isNotEmpty() }
    }
    val hasOwnPlace get() = ownPlace != null

    /** As [place] has it, for where you are. */
    private val standing get() = ownPlace?.value?.let { if (it == COLUMN) "" else it } ?: place.value

    /** Puts it at [text], or into its column when that is empty: here only when it has a place of its own here. */
    fun stand(text: String) {
        ownPlace?.set(text.ifEmpty { COLUMN }) ?: place.set(text)
    }

    /** Whether it stands on [island] where it stands here. */
    fun isAlike(island: String) = placeOn(island).value == standing.ifEmpty { COLUMN }

    /** Gives it the place on [island] that it has here; without [isOwn] the usual one. */
    fun copy(island: String, isOwn: Boolean) {
        placeOn(island).set(if (isOwn) standing.ifEmpty { COLUMN } else "")
    }

    private fun placeOn(island: String) = places.getOrPut(island) {
        add("place@${word(island)}", place.title, "", Kind.Text).also {
            it.isFolded = true
            if (island == at) here = it
        }
    }

    /** The file, or the island, is another one. */
    internal fun forget() {
        at = null
    }

    val menus =
        if (part.hasMenuChoice) add("menus", "Stay while a menu is open", part.inMenus, Kind.Switch) else null

    /** The names of the lines that you hid. */
    val without: Setting<String>? =
        if ((part as? ListPart)?.hidesLines == true) add("without", "Hidden lines", "", LINES) { restyle() } else null

    /** Islands with commas between, or [NOWHERE]. */
    val hidden = add("hidden", "Islands where it is hidden", "", HIDDEN)

    init {
        // What the editor cannot change has no place in the settings either.
        if (part.home != Zone.STRIP && part.home != Zone.OVER) {
            for (setting in listOfNotNull(fold, way, least, column, menus, without, hidden)) {
                setting.group = "HUD: ${part.title}"
            }
        } else {
            // It stands where it is, but it looks as you like.
            fold.group = "HUD: ${part.title}"
        }
    }

    val isHere: Boolean get() {
        val hidden = hidden.value
        return hidden.isEmpty() || (hidden != NOWHERE && Boards.place.island !in hiddenIn())
    }

    val all: List<Setting<*>> get() = rows + islands.values.flatten() +
        listOfNotNull(way, least, column, row, place, menus, without, hidden) + ownPlaces()

    /** Also those on islands where you were not since the game started. */
    private fun ownPlaces(): List<Setting<String>> {
        if (settings.hasIslands) ISLANDS.filter { settings.isFor(word(it)) }.forEach(::placeOn)
        return places.values.toList()
    }

    /** The same rows for one [island]; what they say counts more than all else. */
    fun on(island: String) = islands.getOrPut(island) {
        rows.zip(traits) { row, trait ->
            settings
                .add("${row.key}@${word(island)}", row.title, "", Kind.Own(trait.kind) { row.now() }) { restyle() }
                .also {
                    it.isFolded = true
                    scope.onStop(it::forget)
                }
        }
    }

    private fun onIsland(id: String): String? {
        val island = Boards.place.island
        if (island.isEmpty() || (island !in islands && !settings.isFor(word(island)))) return null
        return on(island).firstOrNull { it.name.substringBefore('@') == Style.name(prefix, id) }?.value?.ifEmpty {
            null
        }
    }

    /** You type the key behind the name of the module, where a space would end it. */
    private fun word(island: String) = island.replace(' ', '_')

    private fun restyle() {
        Hud.changed(part)
        Style.changed()
    }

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
    fun scale(guiScale: Int, size: String = look.size) =
        when (size) {
            "small" -> (guiScale - 1).coerceAtLeast(1).toFloat() / guiScale
            "large" -> (guiScale + 1).toFloat() / guiScale
            else -> 1f
        }

    private fun <T : Any> add(
        name: String,
        title: String,
        default: T,
        kind: Kind<T>,
        changed: () -> Unit = { Hud.changed(part) },
    ): Setting<T> {
        val setting = settings.add("${scope.name}.${Style.name(prefix, name)}", title, default, kind) { changed() }
        setting.isLayout = true
        scope.onStop(setting::forget)
        return setting
    }

    companion object {
        const val NOWHERE = "everywhere"

        /** In place of a place on an island: in its column there, although you put it elsewhere on the others. */
        private const val COLUMN = "column"
        val SIZES = listOf("small", "normal", "large")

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
        internal val LINES = RowsKind("Add a line")
        private val HIDDEN = RowsKind("Add an island", fits = { it == NOWHERE || it in ISLANDS })
        private val COLUMNS = mapOf(Zone.LEFT to "left", Zone.CORNER to "left", Zone.NOTES to "right")
    }
}
