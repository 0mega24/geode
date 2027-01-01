package dev.omega24.geode.module.goal

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.Tally
import dev.omega24.geode.game.Times
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.short
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/** One faint line at the bottom left with the thing you work for. Gone while you write in the chat. */
class Main : Module() {
    override val title = "Goals"
    override val help = "/geode goals add 80 Flawless Ruby"

    override fun Scope.start() {
        lateinit var line: Line
        val time = switch("time", "Time left") { line.read() }
        val tells by switch("reached", "Send a message when you reach your goal")
        line = Line { time.value }
        Session.changed.listen { line.read() }
        Goals.changed.listen { line.read() }
        Theme.changed.listen { line.read() }
        Goals.follow(this) { reached ->
            if (tells) reached.forEach { Chats.tell("§aYou have reached your goal: §f$it") }
            line.read()
        }
        show(line)
        line.read()
        command("goals", "what you work for: add 80 Flawless Ruby, remove, first", { typed ->
            when {
                typed.isEmpty() -> listOf("add", "remove", "first")
                typed.size == 1 && typed[0] != "add" -> Goals.all.map { it.item }
                else -> emptyList()
            }
        }, ::goals)
    }

    private fun goals(line: String): String {
        val word = line.substringBefore(' ')
        val rest = line.substringAfter(' ', "")
        val known = Goals.all.firstOrNull { it.item.equals(rest.trim(), ignoreCase = true) }
        when (word) {
            "" -> Unit
            "add" -> Goals.add(Goals.read(rest) ?: return "§cWrite what, such as /geode goals add 80 Flawless Ruby")
            "remove" -> Goals.remove(known ?: return "§cNo goal has this name: $rest")
            "first" -> Goals.first(known ?: return "§cNo goal has this name: $rest")
            else -> return "§cUnknown: $word. §7It is add, remove or first"
        }
        return Goals.all.joinToString("\n") { "§f$it §7${progress(it)}" }.ifEmpty { "§7You have no goals" }
    }

    private fun progress(goal: Goal) = when {
        goal.isReached -> "complete"
        goal.amount == 0L -> ""
        else -> "you have ${Goals.have(goal)?.let { short(it.toDouble()) } ?: "?"}"
    }
}

private class Line(private val hasTime: () -> Boolean) : HudPart("goal", Zone.LOW, 0) {
    override val kind get() = PartKind.VALUE
    private var texts = List<Component>(3) { Component.empty() }
    private val text get() = texts[form]

    override var visible = false
        private set
    override val hasForms get() = true
    override val forms get() = 2
    override val width get() = minOf(across, Minecraft.getInstance().font.width(text) + 3)
    override val height get() = 9
    override val comes get() = TEXT + (Style.NUMBERS to "short")

    fun read() {
        val goal = Goals.now
        visible = goal != null
        if (goal == null) return
        val have = Goals.have(goal)
        val count = if (goal.amount == 0L) "" else " §f${have?.let(look::number) ?: "?"}/${look.number(goal.amount)}"
        val time = if (goal.amount == 0L) "" else time(goal, have)
        // Without room first the time goes and then the name, if there is a number.
        texts = listOf("§7${goal.item}$count$time", "§7${goal.item}$count", count.ifEmpty { "§7${goal.item}" })
            .map { Theme.paint(it, look.ink) }
    }

    private fun time(goal: Goal, have: Long?): String {
        if (!hasTime() || have == null || have >= goal.amount) return ""
        val rate = Goals.perHour(goal) ?: return ""
        return " §8" + Times.minutes(((goal.amount - have) / rate * Tally.HOUR).toLong() + 60_000)
    }

    override fun Canvas.draw() = text(font.short(text, across - 3), 3, 0)
}
