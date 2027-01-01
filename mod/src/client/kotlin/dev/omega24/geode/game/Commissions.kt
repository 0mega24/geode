package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.data.HypixelValues

/** Your commissions that are not done. The chat tells it up to three seconds before the tab list does. */
object Commissions {
    private val DONE by HypixelValues.pattern("mining.commission_done")

    /** What the chat called done, and how far the tab list had it then. */
    private val done = HashMap<String, Float>()

    /** The name of each, as the chat writes it. */
    val completed = Signal<String>()

    fun open(tab: TabList = ScreenTextReader.tab) =
        tab.commissions.filter { it.percent < 100 && it.name.lowercase() !in done }

    internal fun start(scope: Scope) = with(scope) {
        Chats.heard.listen { heard(it.plain, ScreenTextReader.tab) }
        ScreenTextReader.tabRead.listen(::read)
        GameEvents.world.listen { done.clear() }
    }

    fun heard(line: String, tab: TabList) {
        val said = DONE.find(line)?.groupValues?.get(1) ?: return
        completed.send(said)
        val name = said.lowercase()
        done[name] = tab.commissions.firstOrNull { it.name.lowercase() == name }?.percent ?: return
    }

    /** It is forgotten when the tab list knows it too, or when you have the same one again from the start. */
    fun read(tab: TabList) {
        val now = tab.commissions.associate { it.name.lowercase() to it.percent }
        done.entries.removeIf { (name, percent) -> now[name].let { it == null || it >= 100 || it < percent } }
    }
}
