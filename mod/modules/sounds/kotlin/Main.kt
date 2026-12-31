package dev.omega24.geode.module.sounds

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look

class Main : Module() {
    override val page = SettingsPage.ALERTS
    override val title = "Sounds"
    override val help = "/geode last-sounds"

    override fun Scope.start() {
        val foraging by switch("foraging", "Mute phantoms and falling trees", false)
        var list = Loudness("")
        val text by setting(
            "muted",
            "Mute or quieter",
            "",
            Loudness.ROWS,
        ) {
            list = Loudness(it)
        }
        list = Loudness(text)
        look(WorldRenderTweaks::loudness) { name: String ->
            if (foraging && Boards.place.island in FORESTS && NOISE.any(name::startsWith)) 0f else list.of(name)
        }
        command("last-sounds", "names of the sounds you just heard") {
            WorldRenderTweaks.lastSounds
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
