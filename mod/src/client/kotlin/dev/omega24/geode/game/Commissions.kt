package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.Values

/** Your commissions that are not done. The chat tells it up to three seconds before the tab list does. */
object Commissions {
    private val DONE by Values.pattern("mining.commission_done")

    /** What the chat called done, and how far the tab list had it then. */
    private val done = HashMap<String, Float>()

    fun open(tab: TabList = Stats.tab) =
        tab.commissions.filter { it.percent < 100 && it.name.lowercase() !in done }

    internal fun start(scope: Scope) = with(scope) {
        Chats.heard.listen { heard(it.plain, Stats.tab) }
        Stats.tabRead.listen(::read)
        Incoming.world.listen { done.clear() }
    }

    fun heard(line: String, tab: TabList) {
        val name = DONE
            .find(line)
            ?.groupValues
            ?.get(1)
            ?.lowercase() ?: return
        done[name] = tab.commissions.firstOrNull { it.name.lowercase() == name }?.percent ?: return
    }

    /** It is forgotten when the tab list knows it too, or when you have the same one again from the start. */
    fun read(tab: TabList) {
        val now = tab.commissions.associate { it.name.lowercase() to it.percent }
        done.entries.removeIf { (name, percent) -> now[name].let { it == null || it >= 100 || it < percent } }
    }
}
