package dev.omega24.geode.hud

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Settings
import dev.omega24.geode.game.Boards
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.resources.Identifier

/** The HUD: which parts are there, what of the game they hide, and where each of them stands. */
object Hud {
    const val STRIP_HEIGHT = 18
    internal const val MARGIN = Space.APART

    /** Tests hear here that a part was drawn. */
    var seen: ((HudPart) -> Unit)? = null

    /** Where each part of the last frame stands. */
    val drawn = HashMap<HudPart, ScreenRectangle>()

    /**
     * What each part of the last frame takes, but for those in the strip. One that you placed also keeps the room that
     * it needs when it is at its largest, so it and its neighbours do not jump when it is empty.
     */
    val taken = LinkedHashMap<HudPart, ScreenRectangle>()

    /** Whether a part of the last frame says your level. */
    var hasLevel = false
        private set

    internal var parts = emptyMap<Zone, List<PlacedPart>>()
        private set

    /** Those that you placed, and the zones without them. */
    internal var placed = emptyList<PlacedPart>()
        private set
    internal var columns = emptyMap<Zone, List<PlacedPart>>()
        private set

    /** What of the game is hidden, and by how many. */
    internal val hidden = HashMap<Identifier, Int>()
    private lateinit var settings: Settings

    val hasStrip get() = Boards.place.inSkyBlock && Zone.STRIP in parts

    /** Whether the strip, or the line that you write, takes the bottom of the screen. */
    internal val hasFloor get() = hasStrip || ChatBox.isOpen

    /** Whether the hotbar of the game is there. */
    val hasHotbar get() = VanillaHudElements.HOTBAR !in hidden

    private val all get() = parts.values.flatten()

    /** Everything that the Move HUD screen can change. */
    val movable get() = all
        .map { it.part }
        .filter { it.zone != Zone.STRIP && it.zone != Zone.OVER }

    /** The parts of the module with this id. */
    fun of(id: String) = all
        .filter { it.scope.name == id }
        .map { it.part }

    /** The id of the module that shows [part]. */
    fun owner(part: HudPart) = all
        .firstOrNull { it.part === part }
        ?.scope
        ?.name

    internal fun start(core: Scope, settings: Settings) {
        this.settings = settings
        Style.watch(core, settings)
    }

    /** Shows [part] while the module runs, in SkyBlock only. */
    fun show(scope: Scope, part: HudPart) {
        val entry = PlacedPart(part, scope)
        if (part.name == scope.name) part.main = settings.title(scope.name)
        part.layout = Layout(settings, scope, part)
        put(all + entry)
        scope.onStop { put(all - entry) }
    }

    /** Takes a vanilla part off the screen while the module runs. */
    fun hide(scope: Scope, vararg vanilla: Identifier) {
        vanilla.forEach { hidden.merge(it, 1, Int::plus) }
        scope.onStop { vanilla.forEach { hidden.computeIfPresent(it) { _, n -> if (n == 1) null else n - 1 } } }
    }

    private fun put(entries: List<PlacedPart>) {
        OwnPlaces.isStale = true
        ZoneColumns.forget()
        parts =
            entries
                .sortedBy {
                    it.part.layout.row.value
                        .takeIf { row -> row >= 0 } ?: it.part.order
                }.groupBy { it.part.zone }
        placed = all.filter { it.part.layout.free != null }
        GameHud.parts = parts[Zone.GAME].orEmpty()
        columns = if (placed.isEmpty()) parts else (all - placed.toSet()).groupBy { it.part.zone }
    }

    internal fun changed(part: HudPart) {
        all.firstOrNull { it.part === part }?.forget()
        put(all)
    }

    /** The look of all of them may be another one. */
    internal fun changed() {
        all.forEach {
            it.forget()
            it.part.layout.forget()
        }
        put(all)
    }

    /** A new frame begins. */
    internal fun clear() {
        hasLevel = drawn.keys.any { it.saysLevel }
        drawn.clear()
        taken.clear()
    }

    /** Where a part may be: not outside of the screen and not under the strip. */
    fun limit(width: Int, height: Int) =
        ScreenRectangle(0, 0, width, height - if (hasFloor) STRIP_HEIGHT else 0)

    /** The same without the margin that the parts of Geode keep. */
    fun area(width: Int, height: Int): ScreenRectangle {
        val low = if (hasFloor) STRIP_HEIGHT + 3 else MARGIN
        return ScreenRectangle(MARGIN, MARGIN, width - 2 * MARGIN, height - MARGIN - low)
    }
}

fun Scope.show(part: HudPart) = Hud.show(this, part)

fun Scope.hide(vararg vanilla: Identifier) = Hud.hide(this, *vanilla)

/** Draws a part of the game in another way while the module runs; [own] can still ask for that of the game. */
fun Scope.redraw(vanilla: Identifier, own: (GuiGraphicsExtractor, Runnable) -> Unit) {
    GameHud.drawings[vanilla] = own
    onStop { GameHud.drawings.remove(vanilla, own) }
}
