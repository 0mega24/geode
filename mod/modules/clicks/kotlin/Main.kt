package dev.omega24.geode.module.clicks

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.RowPointer
import net.minecraft.client.Minecraft

/** What the mouse does on the lines of the scoreboard while the chat or a menu is open, as CustomScoreboard has it. */
class Main : Module() {
    override fun Scope.start() {
        val runs by switch("commands", true)
        val hints by switch("hints", true)
        val copies by switch("copy", true)
        RowPointer.pressed.listen { press ->
            val row = press.row
            press.isUsed = true
            when {
                copies && row.unknown.isNotEmpty() -> copy(row.unknown)
                runs && row.command.isNotEmpty() -> Chats.send(row.command)
                else -> press.isUsed = false
            }
        }
        RowPointer.pointed.listen { at ->
            if (!hints) return@listen
            val lines = at.row.hint + ends(at.row, runs, copies)
            if (lines.isEmpty()) return@listen
            val font = Minecraft.getInstance().font
            at.graphics.setTooltipForNextFrame(font, lines.flatMap { font.split(Theme.paint(it), WIDTH) }, at.x, at.y)
        }
    }

    private fun ends(row: CardRow, runs: Boolean, copies: Boolean) = when {
        row.unknown.isNotEmpty() && copies -> {
            listOf(
                "§7Unknown line",
                "§eClick to copy for a report",
            )
        }

        row.command.isNotEmpty() && runs -> {
            listOf("§eClick for ${row.command}")
        }

        else -> {
            emptyList()
        }
    }

    private fun copy(line: String) {
        Minecraft.getInstance().keyboardHandler.clipboard = ScreenTextReader.report(line)
        Chats.tell("§7Copied, without names")
    }

    private companion object {
        const val WIDTH = 200
    }
}
