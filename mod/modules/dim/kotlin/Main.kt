package dev.omega24.geode.module.dim

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look

class Main : Module() {
    override val page = SettingsPage.LOOK
    override val title = "Dim world and menus"
    override val onByDefault get() = false

    override fun Scope.start() {
        val world by setting("world", "Darker world", 20, Kind.Number(0..80, 5, "%"))
        val menus by setting("menus", "Dark behind menus", 75, Kind.Number(0..95, 5, "%"))
        look(WorldRenderTweaks::worldDim) { world / 100f }
        look(WorldRenderTweaks::menuDim) { menus / 100f }
    }
}
