package dev.omega24.geode.module.dim

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Look.look

class Main : Module() {
    override val page = Page.LOOK
    override val title = "Dark mode"
    override val help = "Makes the world darker under the HUD, and sets how dark it is behind a menu"
    override val onByDefault get() = false

    override fun Scope.start() {
        val world by setting("world", "Darker world", 20, Kind.Number(0..80, 5, "%"))
        val menus by setting("menus", "Dark behind menus", 75, Kind.Number(0..95, 5, "%"))
        look(Look::worldDim) { world / 100f }
        look(Look::menuDim) { menus / 100f }
    }
}
