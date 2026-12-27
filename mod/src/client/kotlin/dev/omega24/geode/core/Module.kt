package dev.omega24.geode.core

import net.minecraft.client.gui.screens.Screen

/** Where a module stands in the settings. */
enum class Page(val title: String) {
    HUD("HUD"),
    LOOK("Look"),
    ITEMS("Items and menus"),
    CHAT("Chat"),
    KEYS("Keys, commands"),
    ALERTS("Alerts"),
    TRACKERS("Trackers, luck"),
    WAYPOINTS("Waypoints"),
    MINING("Mining"),
    FARMING("Farming"),
    FISHING("Fishing"),
    FOREST("Forest, hunting"),
    COMBAT("Combat"),
    DUNGEONS("Dungeons"),
    RIFT("Rift, events"),
    SYSTEM("System"),
}

/**
 * One part of Geode that can come and go while the game runs. It lives in its own jar, in the class
 * `dev.omega24.geode.module.<id>.Main`, and may use the core but not another module.
 *
 * All that it starts goes through its [Scope], so stopping it is never the module's own work.
 */
abstract class Module {
    lateinit var id: String
        internal set
    lateinit var settings: Settings
        internal set

    abstract val page: Page

    /** The name in the settings. */
    abstract val title: String

    /** What it does, in one line. */
    abstract val help: String
    open val onByDefault get() = true

    /** A screen of its own, for what does not fit in a list of settings. It gets the screen to go back to. */
    open val screen: ((Screen?) -> Screen)? get() = null

    abstract fun Scope.start()

    protected fun <T : Any> Scope.setting(
        name: String,
        title: String,
        default: T,
        kind: Kind<T>,
        changed: (T) -> Unit = {},
    ) = settings.add("$id.$name", title, default, kind, changed).also { onStop(it::forget) }

    protected fun Scope.switch(name: String, title: String, default: Boolean = true, changed: (Boolean) -> Unit = {}) =
        setting(name, title, default, Kind.Switch, changed)
}
