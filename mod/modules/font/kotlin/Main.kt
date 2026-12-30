package dev.omega24.geode.module.font

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Letters
import dev.omega24.geode.game.Look.look
import net.fabricmc.loader.api.FabricLoader

class Main : Module() {
    override val page = Page.LOOK
    override val title = "Smooth font"
    override val help = "A resource pack with letters of its own wins"

    override fun Scope.start() {
        if (wasOff(FabricLoader.getInstance().gameDir)) {
            Modules.set(id, false)
        } else {
            look(Letters::draw, Smooth::draw)
        }
    }
}
