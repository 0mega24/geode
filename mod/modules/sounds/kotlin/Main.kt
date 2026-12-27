package dev.omega24.geode.module.sounds

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Look.look

class Main : Module() {
    override val page = Page.ALERTS
    override val title = "Mute sounds"
    override val help = "Mutes single sounds. /geode last-sounds names what you just heard"

    override fun Scope.start() {
        val foraging by switch("foraging", "Mute phantoms on foraging islands", false)
        var muted = emptyList<String>()

        fun read(text: String) {
            muted = text.split(',').map { it.trim().removePrefix("minecraft:") }.filter { it.isNotEmpty() }
        }
        val list by setting("muted", "Mute these, with commas between", "", Kind.Text, ::read)
        read(list)
        look(Look::mutes) { name: String ->
            name in muted || (foraging && name.startsWith("entity.phantom") && Boards.place.island in FORESTS)
        }
        command("last-sounds", "names of the sounds you just heard") {
            Look.lastSounds
                .toList()
                .asReversed()
                .joinToString("\n") { "§f$it" }
                .ifEmpty { "§7Nothing yet" }
        }
    }

    private companion object {
        val FORESTS = setOf("The Park", "Moonglade Marsh")
    }
}
