package dev.omega24.geode.core

/** Everything one running module holds on to. When it stops, all of it is let go, newest first. */
class Scope(
    val name: String,
    val meter: Meter = Meter(),
    private val onFail: (Throwable) -> Unit = { throw it },
) {
    private val stops = ArrayDeque<() -> Unit>()

    fun onStop(run: () -> Unit) = stops.addFirst(run)

    /** For what runs only at times: stop it, and fill it again. It counts for this one and ends with it. */
    fun part() = Scope(name, meter, onFail).also { onStop(it::stop) }

    fun <T> Signal<T>.listen(run: (T) -> Unit) = listen(this@Scope, run)

    /** `/geode <word> <rest>`. The text that [run] returns is shown in chat. */
    fun command(
        word: String,
        help: String,
        next: (List<String>) -> List<String> = { emptyList() },
        run: (String) -> String,
    ) {
        Commands.add(word, help, next, run)
        onStop { Commands.remove(word) }
    }

    fun fail(error: Throwable) = onFail(error)

    fun stop() {
        while (stops.isNotEmpty()) {
            try {
                stops.removeFirst()()
            } catch (e: Throwable) {
                log.error("{} did not clean up", name, e)
            }
        }
    }
}
