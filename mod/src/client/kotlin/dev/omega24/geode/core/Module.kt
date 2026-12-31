package dev.omega24.geode.core

import net.minecraft.client.gui.screens.Screen

/** Where a module stands in the settings. */
enum class SettingsPage(val title: String) {
    HUD("HUD"),
    LOOK("Video"),
    WORLD("World"),
    ITEMS("Items and menus"),
    CHAT("Chat"),
    KEYS("Keys and commands"),
    ALERTS("Alerts and timers"),
    TRACKERS("Goals and trackers"),
    WAYPOINTS("Waypoints"),
    MINING("Mining"),
    FARMING("Farming"),
    FISHING("Fishing"),
    FOREST("Foraging and hunting"),
    COMBAT("Combat"),
    DUNGEONS("Dungeons"),
    RIFT("Events and Rift"),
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

    abstract val page: SettingsPage

    /** The name in the settings. */
    abstract val title: String

    /** Only what the name and the screen do not show by themselves, in one line. */
    open val help get() = ""
    open val onByDefault get() = true

    /** A screen of its own, for what does not fit in a list of settings. It gets the screen to go back to. */
    open val screen: ((Screen?) -> Screen)? get() = null

    abstract fun Scope.start()

    private var group = ""

    /** All settings after this stand under [title] in the settings. */
    protected fun group(title: String) {
        group = title
    }

    protected fun <T : Any> Scope.setting(
        name: String,
        title: String,
        default: T,
        kind: Kind<T>,
        changed: (T) -> Unit = {},
    ) = settings.add("$id.$name", title, default, kind, changed).also {
        it.group = group
        onStop(it::forget)
    }

    protected fun Scope.switch(name: String, title: String, default: Boolean = true, changed: (Boolean) -> Unit = {}) =
        setting(name, title, default, Kind.Switch, changed)
}
