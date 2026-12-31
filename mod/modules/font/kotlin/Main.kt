package dev.omega24.geode.module.font

import com.mojang.blaze3d.platform.NativeImage
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.FontTextureSwap
import net.fabricmc.loader.api.FabricLoader

class Main : Module() {
    override val page = SettingsPage.LOOK
    override val title = "Font"
    override val help = "A resource pack with letters of its own wins"

    override fun Scope.start() {
        if (wasOff(FabricLoader.getInstance().gameDir)) {
            Modules.set(id, false)
        } else {
            val letters = setting("letters", "Letters", "smooth", Kind.Choice(LETTERS.keys.toList())) {
                FontTextureSwap.draw = LETTERS[it]
            }
            FontTextureSwap.draw = LETTERS[letters.value]
            onStop { FontTextureSwap.draw = null }
        }
    }
}

/** How each choice makes its letters out of those of the game. */
private val LETTERS: Map<String, ((NativeImage) -> NativeImage)?> = mapOf(
    "vanilla" to null,
    "smooth" to Smooth::draw,
    "geode" to Own::pixels,
    "smooth geode" to Own::smooth,
)
