package dev.omega24.geode.module.chat

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Message
import dev.omega24.geode.game.Phone
import dev.omega24.geode.game.PlayerChat
import dev.omega24.geode.game.RomanLevels
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.without
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.ChatLine
import dev.omega24.geode.hud.ChatLines
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Style
import java.util.Optional

/** The chat in its own place, with spam as one small line and repeats counted. */
class Main : Module() {
    override val title = "Chat window"
    override val help = "Right click copies a message"

    override fun Scope.start() {
        ChatBox.own(this)
        val words = ChatBox.Split.entries.map { it.word }
        val split = setting("split", "Players, server and mods", words[0], Kind.Choice(words, OLD)) { word ->
            ChatBox.split = ChatBox.Split.entries.first { it.word == word }
        }
        ChatBox.split = ChatBox.Split.entries.first { it.word == split.value }
        onStop { ChatBox.split = ChatBox.Split.TABS }
        look()
        val stack by switch("stack", "Count repeats in one line")
        val next by switch("next", "Only repeats right after each other", false)
        val topics = Topic.entries.associateWith {
            setting(it.name.lowercase(), it.title, it.default.word, if (it == Topic.DEATHS) DEATHS else SHOW)
        }
        val adds by switch("adds", "One line for rewards that come again")
        val near by switch("near", "Sky Mall and Lottery only on islands of their skill")
        val claim = setting("claim", "Click on a commission that is done", Phone.HOW[0], Kind.Choice(Phone.HOW)) {
            Phone.how = it
        }
        Phone.how = claim.value
        onStop { Phone.how = Phone.HOW[0] }
        val deaths = topics.getValue(Topic.DEATHS)
        val seen = Seen()
        GameEvents.tick.listen { if (deaths.value == NEAR) seen.look(Minecraft.getInstance()) }
        val reader =
            Compact(
                { adds },
                { Boards.place.island.takeIf { near } },
                Phone::claim,
                { deaths.value != NEAR || Boards.place.island in TEAMS || seen.has(it) },
            ) { topic ->
                val show = Show.entries.firstOrNull { it.word == topics.getValue(topic).value } ?: Show.SMALL
                if (show == Show.TOAST && !Alerts.raised.isHeard) Show.SMALL else show
            }
        val repeats = Repeats()
        val ranks by setting("ranks", "Player ranks", "full", Names.RANKS)
        val levels by switch("levels", "SkyBlock levels of players")
        val channels by setting("channels", "Channel names", "full", Names.CHANNELS)
        val peek by setting("peek", "Show history key", "key.keyboard.z", Kind.Key)
        ChatBox.peek = { GameEvents.isHeld(peek) }
        onStop { ChatBox.peek = { false } }

        fun tellLate(isOver: Boolean = false) {
            if (Minecraft.getInstance().level == null) return
            while (true) {
                when (val late = reader.late(isOver) ?: return) {
                    is Compact.Sum -> {
                        late.line.component().let {
                            put(late, Message(it))
                            Chats.tell(it)
                        }
                    }

                    is Compact.End -> {
                        if (late.isToast) toast(late) else end(late.line)?.let(Chats::tell)
                    }

                    is Compact.Toast -> {
                        Alerts.toast(late.text, late.key)
                    }

                    is Compact.Hide, is Compact.Hold, is Compact.More, is Compact.Own, is Compact.Short -> {
                        error("$late is never late")
                    }
                }
            }
        }
        GameEvents.tick.listen { tellLate() }
        Boards.placeChanged.listen { place -> reader.arrived(place.island).forEach(::tell) }
        GameEvents.world.listen { tellLate(isOver = true) }
        onStop { tellLate(isOver = true) }
        Chats.heard.listen { message ->
            if (ChatLines.takes(message)) return@listen
            // It has to hear each one, because some messages belong together.
            val result = reader.read(message.coded) { hover(message.text) }
            if (result != null) apply(message, result)
            if (PlayerChat.read(message.plain) != null) {
                message.shown = message.shown.without(Names.extra(message.shown.string, ranks, levels, channels))
            }
            val key = result?.key.takeIf { !message.isHidden }
            if (result is Compact.Sum) {
                // Its numbers are amounts, so it gets no count of repeats behind them.
                put(result, message)
            } else if (key != null) {
                ChatLines.put(key, message)
            } else if (stack && !message.isHidden && !message.plain.startsWith(INDENT)) {
                repeats.count(message, next)
            }
        }
    }

    private companion object {
        /** A third way was a coloured line before each message. */
        val OLD = mapOf("lines" to "tabs")

        /** A line of a block: the same one in another block is not a repeat. */
        const val INDENT = "  "
    }

    private fun Scope.look() {
        val looks = ChatLines.ChatLineStyle.entries
        val look = setting("look", "Our lines", looks[0].word, Kind.Choice(looks.map { it.word })) { word ->
            ChatLines.look = looks.first { it.word == word }
        }
        ChatLines.look = looks.first { it.word == look.value }
        val ways = ChatLines.Together.entries
        val kind = Kind.Choice(ways.map { it.word })
        val together = setting("together", "Things that belong together", ways[0].word, kind) { word ->
            ChatLines.together = ways.first { it.word == word }
        }
        ChatLines.together = ways.first { it.word == together.value }
        onStop {
            ChatLines.look = looks[0]
            ChatLines.together = ways[0]
        }
    }

    /** The lines of a block that is not whole yet. */
    private val held = ArrayList<Component>()

    /** The line of the block, with all of the block when you point at it; null when the block came back whole. */
    private fun end(line: ChatLine?): Component? {
        val block = held.toList()
        held.clear()
        if (line == null) {
            block.forEach(ChatLines::back)
            return null
        }
        val all = Component.literal(block.joinToString("\n") { RomanLevels.inNumbers(it.string.trim()) })
        val click = block.firstNotNullOfOrNull { style(it)?.clickEvent }
        return Component.empty().append(line.component()).withStyle {
            it.withHoverEvent(HoverEvent.ShowText(all)).withClickEvent(click)
        }
    }

    /** False when the block came back whole. */
    private fun toast(end: Compact.End): Boolean {
        end(end.line) ?: return false
        end.line?.let { Alerts.toast(it.text, it.text) }
        return true
    }

    private fun tell(result: Compact.Result) {
        if (result is Compact.Toast) Alerts.toast(result.text, result.key)
        if (result is Compact.Own) Chats.tell(result.line.component())
    }

    private fun apply(message: Message, result: Compact.Result) {
        when (result) {
            is Compact.Hide -> {
                message.isHidden = true
            }

            is Compact.Hold -> {
                message.isHidden = true
                held += message.text
            }

            is Compact.End -> {
                end(message, result)
            }

            is Compact.Toast -> {
                message.isHidden = true
                Alerts.toast(result.text, result.key)
            }

            is Compact.Short -> {
                message.shown = small(Theme.paint(result.text), message.text)
            }

            is Compact.Own -> {
                message.shown = small(result.line.component(), message.text)
            }

            is Compact.More -> {
                message.shown = ChatLines.line(result.key)?.let { more(it, result.text) } ?: message.text
            }

            is Compact.Sum -> {
                message.shown = result.line.component()
            }
        }
    }

    private fun end(message: Message, result: Compact.End) {
        val line = if (result.isToast) null else end(result.line)
        message.isHidden = (result.isToast && toast(result)) || (result.isNext && line == null)
        message.shown = line ?: message.text
        if (result.isNext) held += message.text
    }

    private fun hover(text: Component) = text
        .visit({ style, _ -> Optional.ofNullable((style.hoverEvent as? HoverEvent.ShowText)?.value()) }, Style.EMPTY)
        .map { it.coded }
        .orElse(null)

    private fun put(sum: Compact.Sum, message: Message) {
        if (!sum.isAgain) ChatLines.close(sum.key)
        ChatLines.put(sum.key, message)
    }

    /** The same [line], with [text] below what shows when you point at it. */
    private fun more(line: Component, text: String): Component {
        val hover = Component.empty()
        (line.style.hoverEvent as? HoverEvent.ShowText)?.let { hover.append(it.value).append("\n") }
        return line.copy().withStyle { it.withHoverEvent(HoverEvent.ShowText(hover.append(Theme.paint(text)))) }
    }

    /** The first part of [text] with a click or something to show when you point at it. */
    private fun style(text: Component): Style? = text
        .visit(
            { style, _ -> Optional.ofNullable(style.takeIf { it.clickEvent != null || it.hoverEvent != null }) },
            Style.EMPTY,
        ).orElse(null)

    /** Clicks and what shows when you point at it stay as they were. */
    private fun small(text: Component, old: Component): Component {
        val style = style(old)
        return Component.empty().append(text).withStyle {
            it
                .withFont(ChatBox.SMALL)
                .withClickEvent(style?.clickEvent)
                .withHoverEvent(style?.hoverEvent)
        }
    }
}

/** There you fight together, however far away the others are. */
private val TEAMS = listOf("Catacombs", "Kuudra")

private val SHOW = Kind.Choice(Show.entries.map { it.word })

/** Small, and only of players who were near you. */
private const val NEAR = "near"
private val DEATHS = Kind.Choice(Show.entries.map { it.word } + NEAR)

/** The idea is from CompactChat (caoimhebyrne/compact-chat, MIT): the old line goes and the new one has the count. */
private class Repeats {
    private class Seen(var count: Int, var time: Long, var line: Message)

    private val seen = LinkedHashMap<String, Seen>()

    /** With [next] only the one right before is a repeat. */
    fun count(message: Message, next: Boolean) {
        val now = Dates.now()
        seen.values.removeIf { now - it.time > FORGET }
        val text = all(message.shown)
        if (next) seen.keys.retainAll { it == text }
        val old = seen[text]
        if (old == null) {
            seen[text] = Seen(1, now, message)
            return
        }
        ChatBox.remove(old.line.shown)
        old.count++
        old.time = now
        old.line = message
        message.shown = message.shown.copy().append(Theme.paint(" §8x${old.count}"))
    }

    /** The words and what shows when you point at them: two messages of the sacks can have the same words. */
    private fun all(text: Component) = buildString {
        text.visit({ style, words ->
            append(words).append(style.hoverEvent ?: "")
            Optional.empty<Unit>()
        }, Style.EMPTY)
    }

    private companion object {
        const val FORGET = 5 * 60_000L
    }
}
