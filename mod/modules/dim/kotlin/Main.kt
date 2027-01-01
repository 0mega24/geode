package dev.omega24.geode.module.dim

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look

class Main : Module() {
    override val title = "Dim world and menus"
    override val onByDefault get() = false

    override fun Scope.start() {
        val world by setting("world", "Darker world", 20, Kind.Number(0..80, 5, "%"))
        val menus by setting("menus", "Dark behind menus", 75, Kind.Number(0..95, 5, "%"))
        val blur by setting("blur", "Blur behind menus", 0, Kind.Number(0..10))
        val where by setting("where", "Dark and blur behind menus", EVERYWHERE, Kind.Choice(listOf(EVERYWHERE, SAFE)))
        val safety = Safety()

        fun isHere() = where == EVERYWHERE || safety.isSafe()
        look(WorldRenderTweaks::worldDim) { world / 100f }
        look(WorldRenderTweaks::menuDim) { if (isHere()) menus / 100f else 0f }
        look(WorldRenderTweaks::menuBlur) { if (blur > 0 && isHere()) blur else 0 }
    }

    private companion object {
        const val EVERYWHERE = "everywhere"
        const val SAFE = "safe places"
    }
}
