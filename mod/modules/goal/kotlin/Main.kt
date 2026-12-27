package dev.omega24.geode.module.goal

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/** One faint line at the bottom left with the thing you work for. Gone while you write in the chat. */
class Main : Module() {
    override val page = Page.TRACKERS
    override val title = "Goal line"
    override val help = "One quiet line at the bottom left with what you work for, such as: 80 Flawless Ruby"

    override fun Scope.start() {
        val line = Line()
        val goal by setting("goal", "Amount and item", "", Kind.Text) { line.set(it) }
        line.set(goal)
        Session.changed.listen { line.count() }
        Theme.changed.listen { line.count() }
        show(line)
    }
}

/** `80 Flawless Ruby`, or a text without a number that is only shown. */
private class Line : HudPart("goal", Zone.LOW, 0) {
    private var item = ""
    private var amount = 0
    private var text: Component = Component.empty()

    override val visible get() = item.isNotEmpty()
    override val width get() = 200
    override val height get() = 9

    fun set(goal: String) {
        val found = GOAL.find(goal.trim())
        amount = found
            ?.groupValues
            ?.get(1)
            ?.replace(",", "")
            ?.toIntOrNull() ?: 0
        item = found?.groupValues?.get(2) ?: goal.trim()
        count()
    }

    fun count() {
        if (item.isEmpty()) return
        text = Theme.paint(if (amount == 0) "§7$item" else "§7$item §f${short(have())}/${short(amount.toDouble())}")
    }

    /** What you carry. shortcut: sacks and storage count once Geode knows what is in them. */
    private fun have(): Double {
        val inventory = Minecraft.getInstance().player?.inventory ?: return 0.0
        return (0 until 36)
            .map(inventory::getItem)
            .filter {
                it.hoverName.string
                    .replace(CODE, "")
                    .contains(item, ignoreCase = true)
            }.sumOf { it.count }
            .toDouble()
    }

    override fun Canvas.draw() = text(text, 3, 0)

    private companion object {
        val GOAL = Regex("""^([\d,]+)x? (.+)$""")
        val CODE = Regex("§.")
    }
}
