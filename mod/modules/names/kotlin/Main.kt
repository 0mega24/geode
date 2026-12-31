package dev.omega24.geode.module.names

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look

class Main : Module() {
    override val page = SettingsPage.LOOK
    override val title = "Name tags and player size"
    override val onByDefault get() = false

    override fun Scope.start() {
        val size by setting("size", "Name tag size", 100, Kind.Number(50..200, 10, "%"))
        switch("own", "Your own name tag") { WorldRenderTweaks.hasOwnName = it }.let {
            WorldRenderTweaks.hasOwnName = it.value
        }
        val self by setting("self", "Your own size", 100, Kind.Number(30..150, 10, "%"))
        look(WorldRenderTweaks::nameSize) { if (Boards.place.inSkyBlock) size / 100f else 1f }
        look(WorldRenderTweaks::ownSize) { if (Boards.place.inSkyBlock) self / 100f else 1f }
        onStop { WorldRenderTweaks.hasOwnName = false }
    }
}
