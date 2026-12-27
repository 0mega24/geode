package dev.omega24.geode.module.outline

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Area
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Scenery.scenery
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult

class Main : Module() {
    override val page = Page.LOOK
    override val title = "Block outline"
    override val help = "The line around the block you look at, where an etherwarp goes and what a tool will take"
    override val onByDefault get() = false

    override fun Scope.start() {
        var reached = emptySet<BlockPos>()

        fun set(color: String, width: Int) {
            // The area of a tool has its own line; one around a single block would cut it up again.
            val line = if (reached.isEmpty()) Theme.named(color) ?: Theme.pink else 0
            Look.outline = Look.Outline(line, width.toFloat())
        }
        lateinit var refresh: () -> Unit
        val color by setting("color", "Colour", "pink", Kind.Choice(Theme.names)) { refresh() }
        val width by setting("width", "Thickness", 3, Kind.Number(1..8)) { refresh() }
        val fill by setting("fill", "Colour inside", 10, Kind.Number(0..60, 5, "%"))
        val etherwarp by switch("etherwarp", "Where an etherwarp goes, green when it works")
        val tools by switch("tools", "What an axe, a wand, the zapper or Pickobulus would take")
        val toolColor by setting("toolColor", "Colour of those blocks", "aqua", Kind.Choice(Theme.names))
        var area = Area.NONE
        Incoming.tick.listen { game ->
            val player = game.player
            val level = game.level
            val new = if (!tools || player == null || level == null || !Boards.place.inSkyBlock) {
                emptySet()
            } else {
                Reach.blocks(player, level).toSet()
            }
            if (new == reached || level == null) return@listen
            reached = new
            refresh()
            area = Area.of(new) { pos, side -> !level.getBlockState(pos.relative(side)).canOcclude() }
        }
        refresh = { set(color, width) }
        refresh()
        Theme.changed.listen { refresh() }
        onStop { Look.outline = null }

        scenery {
            val player = game.player ?: return@scenery
            val inTool = Theme.named(toolColor) ?: Theme.aqua
            area(area, inTool, 2.5f, TOOL_FILL)
            val target = if (etherwarp) Etherwarp.target(player, level) else null
            if (target != null) {
                box(target.box(level), if (target.works) Theme.green else Theme.red)
                return@scenery
            }
            val hit = Minecraft.getInstance().hitResult as? BlockHitResult ?: return@scenery
            if (fill == 0 || reached.isNotEmpty() || hit.type == HitResult.Type.MISS) return@scenery
            val shape = level.getBlockState(hit.blockPos).getShape(level, hit.blockPos)
            // A bit larger, or the colour and the block would fight for the same place.
            if (!shape.isEmpty) {
                val inside = Theme.named(color) ?: Theme.pink
                box(shape.bounds().move(hit.blockPos).inflate(0.003), inside, 0f, fill / 100f)
            }
        }
    }

    private companion object {
        const val TOOL_FILL = 0.15f
    }
}
