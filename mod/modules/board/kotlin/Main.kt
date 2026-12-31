package dev.omega24.geode.module.board

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.hud.BoardLines
import dev.omega24.geode.hud.BoardLines.PowderShown

/** What the scoreboard says, in what order, and when it steps aside. */
class Main : Module() {
    override val title = "Lines of the scoreboard"

    override fun Scope.start() {
        val order = setting("order", "Lines and their order", BoardLines.USUAL.joinToString(), LINES) { arrange(it) }
        val powder = setting("powder", "Amount of powder", PowderShown.AVAILABLE.word, AMOUNTS) { count(it) }
        val chat = switch("chat", "Hide while the chat is open", false) { BoardLines.hidesInChat = it }
        val debug = switch("debug", "Hide while F3 is open", false) { BoardLines.hidesInDebug = it }
        BoardLines.hidesInChat = chat.value
        BoardLines.hidesInDebug = debug.value
        val spent = SpentPowder()
        spent.start(this)
        BoardLines.spent = spent::of
        arrange(order.value)
        count(powder.value)
        onStop(BoardLines::reset)
    }

    private fun arrange(words: String) {
        BoardLines.order = BoardLines.read(LINES.split(words))
        BoardLines.changed.send(Unit)
    }

    private fun count(word: String) {
        BoardLines.powder = PowderShown.entries.first { it.word == word }
        BoardLines.changed.send(Unit)
    }

    private companion object {
        val LINES = ListSetting("Add a line", known = BoardLines.KNOWN)
        val AMOUNTS = Kind.Choice(PowderShown.entries.map { it.word })
    }
}
