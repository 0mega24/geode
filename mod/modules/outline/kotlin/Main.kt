package dev.omega24.geode.module.outline

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Scenery.scenery
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult

class Main : Module() {
    override val page = Page.LOOK
    override val title = "Block outline"
    override val help = "The line around the block you look at, and where an etherwarp will take you"
    override val onByDefault get() = false

    override fun Scope.start() {
        fun set(color: String, width: Int) {
            Look.outline = Look.Outline(Theme.named(color) ?: Theme.pink, width.toFloat())
        }
        lateinit var refresh: () -> Unit
        val color by setting("color", "Colour", "pink", Kind.Choice(Theme.names)) { refresh() }
        val width by setting("width", "Thickness", 3, Kind.Number(1..8)) { refresh() }
        val fill by setting("fill", "Colour inside", 10, Kind.Number(0..60, 5, "%"))
        val etherwarp by switch("etherwarp", "Where an etherwarp goes, green when it works")
        refresh = { set(color, width) }
        refresh()
        Theme.changed.listen { refresh() }
        onStop { Look.outline = null }

        scenery {
            val player = game.player ?: return@scenery
            val target = if (etherwarp) Etherwarp.target(player, level) else null
            if (target != null) {
                box(target.box(level), if (target.works) Theme.green else Theme.red)
                return@scenery
            }
            val hit = Minecraft.getInstance().hitResult as? BlockHitResult ?: return@scenery
            if (fill == 0 || hit.type == HitResult.Type.MISS) return@scenery
            val shape = level.getBlockState(hit.blockPos).getShape(level, hit.blockPos)
            // A bit larger, or the colour and the block would fight for the same place.
            if (!shape.isEmpty) {
                val inside = Theme.named(color) ?: Theme.pink
                box(shape.bounds().move(hit.blockPos).inflate(0.003), inside, 0f, fill / 100f)
            }
        }
    }
}
