package dev.omega24.geode.core

import net.minecraft.client.gui.screens.Screen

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

    /** How you use it, in one line, where the screen does not show it. Warnings and explanations go to the README. */
    open val help get() = ""
    open val onByDefault get() = true

    /** The words behind `/geode` that it adds to its own id. While it is off, they say so. */
    open val commands: List<String> get() = emptyList()

    /** A screen of its own, for what does not fit in a list of settings. It gets the screen to go back to. */
    open val screen: ((Screen?) -> Screen)? get() = null

    abstract fun Scope.start()

    /** Its name stands in `places.txt`. */
    protected fun <T : Any> Scope.setting(
        name: String,
        default: T,
        kind: Kind<T>,
        changed: (T) -> Unit = {},
    ) = settings
        .add("$id.$name", SettingPlaces.name("$id.$name"), default, kind, changed)
        .also { onStop(it::forget) }

    protected fun Scope.switch(name: String, default: Boolean = true, changed: (Boolean) -> Unit = {}) =
        setting(name, default, Kind.Switch, changed)
}
