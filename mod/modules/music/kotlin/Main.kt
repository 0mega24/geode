package dev.omega24.geode.module.music

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.core.log
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft
import java.io.IOException
import kotlin.concurrent.thread

/** What Spotify plays, as the desktop tells it. No account and no web address is asked. */
class Main : Module() {
    override val page = SettingsPage.HUD
    override val title = "Spotify"
    override val help = "Linux with playerctl"
    override val onByDefault get() = false

    override fun Scope.start() {
        val part = Playing()
        val player = Player()
        GameEvents.tick.listen { part.read(player.song) }
        show(part)
        onStop(player::stop)
    }
}

/** A song that plays. */
data class Song(val artist: String, val title: String) {
    companion object {
        /** `Playing<tab>artist<tab>title`; null when nothing plays. */
        fun read(line: String): Song? {
            val parts = line.split('\t', limit = 3)
            if (parts.size < 3 || parts[0] != "Playing" || parts[2].isBlank()) return null
            return Song(clean(parts[1]), clean(parts[2]))
        }

        /** The text comes from outside, so it may not colour ours. */
        private fun clean(text: String) = text.replace(Regex("[§\\p{Cntrl}]"), "").trim()
    }
}

/** One program that runs along and writes a line when the song changes, so nothing is asked again and again. */
private class Player {
    @Volatile
    var song: Song? = null
        private set

    @Volatile
    private var process: Process? = null

    init {
        thread(name = "Geode music", isDaemon = true) {
            try {
                val started = ProcessBuilder(COMMAND).redirectError(ProcessBuilder.Redirect.DISCARD).start()
                process = started
                started.inputReader().forEachLine { song = Song.read(it) }
            } catch (e: IOException) {
                log.info("No song is shown: {}", e.message)
            }
            song = null
        }
    }

    fun stop() {
        process?.destroy()
    }

    private companion object {
        val COMMAND = listOf(
            "playerctl",
            "-p",
            "spotify",
            "-F",
            "metadata",
            "--format",
            "{{status}}\t{{artist}}\t{{title}}",
        )
    }
}

private class Playing : HudPart("music", Zone.RIGHT, 4) {
    override val kind get() = PartKind.VALUE
    private var song: Song? = null
    private var line = ""
    private var artist = ""

    override val width get() = WIDTH
    override val height get() = 19
    override val visible get() = song != null
    override val inMenus get() = false

    fun read(new: Song?) {
        if (new == song) return
        song = new
        line = cut(new?.title.orEmpty())
        artist = cut(new?.artist.orEmpty())
    }

    private fun cut(text: String): String {
        val font = Minecraft.getInstance().font
        return if (font.width(text) <= WIDTH) text else font.plainSubstrByWidth(text, WIDTH - font.width("...")) + "..."
    }

    override fun Canvas.draw() {
        textRight(line, WIDTH, 0)
        textRight(artist, WIDTH, 10, Theme.quiet)
    }

    private companion object {
        const val WIDTH = 120
    }
}
