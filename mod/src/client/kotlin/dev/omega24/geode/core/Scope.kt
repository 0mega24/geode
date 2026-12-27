package dev.omega24.geode.core

/** Everything one running module holds on to. When it stops, all of it is let go, newest first. */
class Scope(val name: String, private val onFail: (Exception) -> Unit = { throw it }) {
    val meter = Meter()
    private val stops = ArrayDeque<() -> Unit>()

    fun onStop(run: () -> Unit) = stops.addFirst(run)

    fun <T> Signal<T>.listen(run: (T) -> Unit) = listen(this@Scope, run)

    /** `/geode <word> <rest>`. The text that [run] returns is shown in chat. */
    fun command(word: String, help: String, run: (String) -> String) {
        Commands.add(word, help, run)
        onStop { Commands.remove(word) }
    }

    fun fail(error: Exception) = onFail(error)

    fun stop() {
        while (stops.isNotEmpty()) {
            try {
                stops.removeFirst()()
            } catch (e: Exception) {
                log.error("{} did not clean up", name, e)
            }
        }
    }
}
