package dev.omega24.geode.module.rules

import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.hud.ChatTab

/** Which tabs stand in the row of the open chat, as the setting says it. All others are in the list behind them. */
object PinnedTabs {
    private const val ALL = "all"
    val ROWS = ListSetting("", known = listOf(ALL) + ChatTab.entries.map { it.word })
    val USUAL = ROWS.join(ChatTab.PINNED.map { it?.word ?: ALL })

    fun read(text: String) = ROWS.split(text).filter { it in ROWS.known }.map { word ->
        ChatTab.entries.find { it.word == word }
    }
}
