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
    override val title = "Sounds"
    override val help = "Mutes sounds or makes them quieter. /geode last-sounds names what you just heard"

    override fun Scope.start() {
        val foraging by switch("foraging", "Mute phantoms and breaking trees on foraging islands", false)
        var list = Loudness("")
        val text by setting(
            "muted",
            "Mute these or give them a loudness: entity.phantom, block.anvil.land 30%",
            "",
            Kind.Text,
        ) {
            list = Loudness(it)
        }
        list = Loudness(text)
        look(Look::loudness) { name: String ->
            if (foraging && Boards.place.island in FORESTS && NOISE.any(name::startsWith)) 0f else list.of(name)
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
        val FORESTS = setOf("The Park", "Moonglade Marsh", "Torrhus Canyon")

        // The falling tree is the sound of a creaking (SkyHanni, MuteTreeSounds).
        val NOISE = listOf("entity.phantom.", "entity.creaking.death")
    }
}
