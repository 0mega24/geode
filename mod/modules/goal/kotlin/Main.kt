package dev.omega24.geode.module.goal

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Menus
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
    override val help = "/geode goals"
    override val screen get() = ::GoalsScreen

    override fun Scope.start() {
        lateinit var line: Line
        val time = switch("time", "Time left") { line.read() }
        val tells by switch("reached", "Send a message when you reach your goal")
        line = Line { time.value }
        Session.changed.listen { line.read() }
        Goals.changed.listen { line.read() }
        Theme.changed.listen { line.read() }
        Goals.follow(this, { Minecraft.getInstance().gui.screen() is GoalsScreen }) { reached ->
            if (tells) reached.forEach { Chats.tell("§aYou have reached your goal: §f$it") }
            line.read()
        }
        show(line)
        line.read()
        val key by setting("key", "Goals key", "", Kind.Key)
        GameEvents.key.listen { if (it == key && it.isNotEmpty() && Boards.place.inSkyBlock) open() }
        val adds by setting("adds", "Add goal key", "key.keyboard.b", Kind.Key.MENU)
        Menus.key.listen { press ->
            if (press.key != adds || press.stack.isEmpty) return@listen
            Chats.tell(Pointed.turn(press.stack) ?: return@listen)
            press.isUsed = true
        }
        command("goals", "what you work for; behind it add 80 Flawless Ruby, remove or first", { typed ->
            when {
                typed.isEmpty() -> listOf("add", "remove", "first")
                typed.size == 1 && typed[0] != "add" -> Goals.all.map { it.item }
                else -> emptyList()
            }
        }, ::goals)
    }

    private fun goals(line: String): String {
        if (line.isEmpty()) {
            open()
            return ""
        }
        val word = line.substringBefore(' ')
        val rest = line.substringAfter(' ', "")
        val known = Goals.all.firstOrNull { it.item.equals(rest.trim(), ignoreCase = true) }
        when (word) {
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

/** After a command the chat closes first, and would take the screen with it. */
private fun open() = Minecraft.getInstance().let { it.schedule { it.gui.setScreen(GoalsScreen(null)) } }

/** How long until you have it, by what this session brings; null while nothing says it. */
internal fun timeLeft(goal: Goal, have: Long?): String? {
    if (have == null || have >= goal.amount) return null
    val rate = Goals.perHour(goal) ?: return null
    return Times.minutes(((goal.amount - have) / rate * Tally.HOUR).toLong() + 60_000)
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
    override val click get() = ::open
    override val comes get() = TEXT + (Style.NUMBERS to "short")

    fun read() {
        val goal = Goals.now
        visible = goal != null
        if (goal == null) return
        val have = Goals.have(goal)
        val count = if (goal.amount == 0L) "" else " §f${have?.let(look::number) ?: "?"}/${look.number(goal.amount)}"
        val time = if (hasTime()) timeLeft(goal, have)?.let { " §8$it" }.orEmpty() else ""
        // Without room first the time goes and then the name, if there is a number.
        texts = listOf("§7${goal.item}$count$time", "§7${goal.item}$count", count.ifEmpty { "§7${goal.item}" })
            .map { Theme.paint(it, look.ink) }
    }

    override fun Canvas.draw() = text(font.short(text, across - 3), 3, 0)
}
