package dev.omega24.geode.core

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

    /** Shown beside the switch. */
    abstract val help: String
    open val onByDefault get() = true

    abstract fun Scope.start()

    protected fun Scope.switch(name: String, default: Boolean, changed: (Boolean) -> Unit = {}) =
        settings.switch("$id.$name", default, changed).also { onStop(it::forget) }

    protected fun Scope.text(name: String, default: String, changed: (String) -> Unit = {}) =
        settings.text("$id.$name", default, changed).also { onStop(it::forget) }
}
