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

    internal fun listen(scope: Scope, run: (T) -> Unit) {
        val listener = Listener(scope, run)
        listeners += listener
        scope.onStop { listeners = listeners.filter { it !== listener }.toTypedArray() }
    }

    fun send(value: T) {
        for (listener in listeners) {
            val start = System.nanoTime()
            try {
                listener.run(value)
            } catch (e: Exception) {
                listener.scope.fail(e)
            }
            listener.scope.meter.add(cost, System.nanoTime() - start)
        }
    }
}
