package dev.omega24.geode.core

import dev.omega24.geode.loader.LiveHooks
import net.minecraft.client.Minecraft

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

    fun <T> Veto<T>.listen(may: (T) -> Boolean) = listen(this@Scope, may)

    /**
     * Runs [ask] at the start of a method of the game, from now on and without a restart. Null lets the method go on;
     * anything else is its answer, or leaves it out when it has none. [type] is its descriptor, for one of several with
     * the name. Only while we build: in the pack of players nothing happens, so what stays becomes a mixin.
     */
    fun hook(owner: Class<*>, method: String, type: String? = null, ask: (self: Any?, args: Array<Any?>) -> Any?) =
        onStop(LiveHooks.hook(owner, method, type) { self, args -> answer { ask(self, args) } }::run)

    private fun answer(ask: () -> Any?): Any? {
        val game = Minecraft.getInstance()
        if (!game.isSameThread) {
            return runCatching(ask).onFailure { game.execute { fail(it) } }.getOrNull()
        }
        var answer: Any? = null
        Perf.run(this, Cost.FRAME) { answer = ask() }
        return answer
    }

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
