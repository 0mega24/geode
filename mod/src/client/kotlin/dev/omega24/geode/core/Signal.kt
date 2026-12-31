package dev.omega24.geode.core

/** What a signal's listeners are counted as in `/geode perf`. */
enum class Cost { FRAME, TICK }

/**
 * Something that happens in the game. Fabric events cannot be left again, so the core listens to them
 * once and passes them on here, where a module can leave at any time. Main thread only.
 */
class Signal<T>(private val cost: Cost = Cost.TICK) {
    private class Listener<T>(val scope: Scope, val run: (T) -> Unit)

    // Replaced, never changed, so a listener may leave while the signal is being sent.
    private var listeners = emptyArray<Listener<T>>()

    /** Whether it is worth making the value. */
    val isHeard get() = listeners.isNotEmpty()

    internal fun listen(scope: Scope, run: (T) -> Unit) {
        val listener = Listener(scope, run)
        listeners += listener
        scope.onStop { listeners = listeners.filter { it !== listener }.toTypedArray() }
    }

    /** For a value that costs something: without a listener it is not made. */
    inline fun sendIfHeard(make: () -> T) {
        if (isHeard) send(make())
    }

    fun send(value: T) {
        for (listener in listeners) Perf.run(listener.scope, cost) { listener.run(value) }
    }
}

/** A question of the game. It goes on unless one listener says no. Main thread only. */
class Veto<T>(cost: Cost = Cost.TICK) {
    private val asked = Signal<T>(cost)
    private var isRefused = false
    val isHeard get() = asked.isHeard

    internal fun listen(scope: Scope, may: (T) -> Boolean) = asked.listen(scope) { if (!may(it)) isRefused = true }

    fun ask(value: T): Boolean {
        // A listener may do something that asks again.
        val outer = isRefused
        isRefused = false
        asked.send(value)
        return !isRefused.also { isRefused = outer }
    }
}
