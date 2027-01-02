package dev.omega24.geode.module.dungeons

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.Hop
import dev.omega24.geode.data.Tools
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.Waypoints.waypoints
import dev.omega24.geode.game.WorldDrawing.scenery
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.NoteCard
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.PartStyle
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket

/** A run of the Catacombs for somebody who is new there: the map, secrets of the room, the score, what to do next, and the puzzles. */
class Main : Module() {
    private var run: Run? = null

    override fun Scope.start() {
        val secrets by switch("secrets")
        val score by switch("score")
        val next by switch("next")
        val map by switch("map")
        val marks by switch("marks")
        val line by switch("line")
        val teleport by switch("teleport")
        val etherwarp by switch("etherwarp", false)
        val breaker by switch("breaker", false)
        val guide = SecretGuide()
        val card = NoteCard("dungeons", 0)
        val step = NextLine()
        val rooms = RoomMap()
        val picture = MapPart(rooms) { map && run?.run { !isOver && !isInBoss } == true }

        fun write() {
            val now = run
            card.set(now?.let { ScoreCard.rows(it, secrets, score) }.orEmpty())
            step.set(now?.takeIf { next }?.let { NextStep.of(it, guide.row) }.orEmpty())
        }
        Boards.settled.listen { place ->
            val floor = Floor.of(place.area)
            if (floor != run?.floor && place.area.isNotEmpty()) run = floor?.let(::Run)
            run?.read(Boards.tab.map { it.plain }, Boards.sidebar.map { it.plain })
            Minecraft.getInstance().player?.let { run?.stand(it.x, it.z) }
            write()
        }
        ScreenTextReader.actionBarChanged.listen {
            run?.bar(it, Dates.now())
            ScreenTextReader.ownsSecrets = secrets && run != null
            write()
        }
        onStop { ScreenTextReader.ownsSecrets = false }
        Chats.heard.listen { run?.hear(it.plain) }
        GameEvents.world.listen {
            run = null
            guide.forget()
            rooms.forget()
            write()
        }
        GameEvents.packet.listen { if (it is ClientboundMapItemDataPacket) rooms.read(it) }
        with(guide) { listen() }
        GameEvents.tick.listen { game ->
            val isLeft = run?.run { !isOver && !isInBoss && !isRoomDone } == true
            val tools = listOfNotNull(
                Hop.TELEPORT.takeIf { teleport },
                Hop.ETHERWARP.takeIf { etherwarp },
                Hop.BREAK.takeIf { breaker },
            )
            val before = guide.row
            guide.hasLine = line
            guide.tick(game, Tools(tools.toSet()), isLeft && (marks || line || next))
            if (guide.row != before) write()
        }
        waypoints { if (marks) guide.marks else emptyList() }
        scenery { guide.draw(this, marks) }
        Theme.changed.listen {
            step.set("")
            picture.paint()
        }
        show(picture)
        show(card)
        show(step)
        val isOn = Puzzle.entries.associateWith { switch(it.setting) }
        PuzzleRooms { isOn.getValue(it).value }.start(this)
    }
}

object ScoreCard {
    /** As `left|right`. */
    fun rows(run: Run, hasSecrets: Boolean, hasScore: Boolean): List<String> {
        val secrets = run.secrets?.takeIf { hasSecrets }
        val score = run.score?.takeIf { hasScore }
        val color = if (secrets != null && secrets.now >= secrets.max) "§a" else "§f"
        return listOfNotNull(
            secrets?.let { "§7This room|$color${it.now}§7/${it.max} secrets" },
            score?.let { "§7Score|§e${it.total} ${it.letter.word}" },
        ) + if (score == null || run.isOver) emptyList() else missing(score)
    }

    /** Two things in a row, as more do not fit. */
    private fun missing(score: Score): List<String> {
        val missing = score.missing ?: return emptyList()
        val name = "§7For ${score.letter.next?.word.orEmpty()}"
        if (missing.isEmpty()) return listOf("$name|§8not in this run")
        return missing.chunked(2).mapIndexed { i, two -> "${if (i == 0) name else ""}|§f${two.joinToString()}" }
    }
}

private class NextLine : HudPart("next", Zone.MIDDLE, 3) {
    override val title get() = "Next step"
    override val kind get() = PartKind.VALUE
    private var words = ""
    private var painted: PartStyle? = null
    private var text: Component = Component.empty()

    fun set(words: String) {
        if (words == this.words && look === painted) return
        this.words = words
        painted = look
        text = Theme.paint("§e$words", look.ink)
    }

    override val visible get() = words.isNotEmpty()
    override val width get() = Minecraft.getInstance().font.width(text)
    override val height get() = 9

    override fun Canvas.draw() = text(text, 0, 0)
}
