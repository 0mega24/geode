package dev.omega24.geode.module.outline

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.BlockGroupOutline
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.WorldDrawing.scenery
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.loader.MixinCalls
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult

class Main : Module() {
    override val title = "Block outline"
    override val onByDefault get() = false

    override fun Scope.start() {
        var reached = emptySet<BlockPos>()

        fun set(color: String, width: Int) {
            // The area of a tool has its own line; one around a single block would cut it up again.
            val line = if (reached.isEmpty()) Theme.named(color) ?: Theme.pink else 0
            WorldRenderTweaks.outline = MixinCalls.Outline(line, width.toFloat())
        }
        lateinit var refresh: () -> Unit
        val color by setting("color", "Colour", "pink", Kind.Choice(Theme.names)) { refresh() }
        val width by setting("width", "Line width", 3, Kind.Number(1..8)) { refresh() }
        val fill by setting("fill", "Fill strength", 10, Kind.Number(0..60, 5, "%"))
        val etherwarp by switch("etherwarp", "Etherwarp target")
        val tools = Tool.entries.associateWith { switch(it.id, it.title) }

        fun isOn(tool: Tool) = tools.getValue(tool).value
        val toolColor by setting("toolColor", "Colour with the right tool", "aqua", Kind.Choice(Theme.names))
        val precision by switch("precision", "Precision Mining")
        var area = BlockGroupOutline.NONE
        val spot = Precise()
        GameEvents.packet.listen { if (precision && Boards.place.inSkyBlock) spot.hear(it, Minecraft.getInstance()) }
        val sweep = Sweep()
        GameEvents.world.listen { sweep.forget() }
        Menus.filled.listen { menu ->
            if (!isOn(Tool.AXE)) return@listen
            val player = Minecraft.getInstance().player ?: return@listen
            sweep.menu(menu, player.mainHandItem, player.armor)
        }
        Chats.heard.listen { message ->
            if (!isOn(Tool.AXE)) return@listen
            val player = Minecraft.getInstance().player ?: return@listen
            sweep.chat(message.plain, player.mainHandItem, player.armor)
        }
        GameEvents.tick.listen { game ->
            val player = game.player
            val level = game.level
            spot.tick(level)
            val isAnyOn = Tool.entries.any(::isOn)
            val new = if (!isAnyOn || player == null || level == null || !Boards.place.inSkyBlock) {
                emptySet()
            } else {
                Reach.blocks(player, level, sweep, ::isOn).toSet()
            }
            if (new == reached || level == null) return@listen
            reached = new
            refresh()
            area = BlockGroupOutline.of(level, new, onlyRim = true)
        }
        command("reach", "how many blocks the tool takes now") { "${reached.size}" }
        refresh = { set(color, width) }
        refresh()
        Theme.changed.listen { refresh() }
        onStop { WorldRenderTweaks.outline = null }
        val pointed = OneBlock()

        scenery {
            val player = game.player ?: return@scenery
            spot.mark?.let { box(it, if (spot.isHit) Theme.green else Theme.aqua, 3f, SPOT_FILL) }
            val inTool = Theme.named(toolColor) ?: Theme.aqua
            area(area, inTool, 2.5f, TOOL_FILL)
            val target = if (etherwarp) Etherwarp.target(player, level, Minecraft.getInstance().hitResult) else null
            if (target != null) {
                area(pointed.area(level, target.at), if (target.works) Theme.green else Theme.red, fill = 0.25f)
                return@scenery
            }
            val hit = Minecraft.getInstance().hitResult as? BlockHitResult ?: return@scenery
            if (fill == 0 || reached.isNotEmpty() || hit.type == HitResult.Type.MISS) return@scenery
            area(pointed.area(level, hit.blockPos), Theme.named(color) ?: Theme.pink, 0f, fill / 100f)
        }
    }

    private companion object {
        const val TOOL_FILL = 0.15f
        const val SPOT_FILL = 0.6f
    }
}

internal val Player.armor
    get() = listOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET).map(::getItemBySlot)

/** The outside of the block that you look at, made again only when that is another one. */
private class OneBlock {
    private var at: BlockPos? = null
    private var state: BlockState? = null
    private var area = BlockGroupOutline.NONE

    fun area(level: BlockGetter, pos: BlockPos): BlockGroupOutline {
        val now = level.getBlockState(pos)
        if (pos != at || now !== state) {
            at = pos
            state = now
            area = BlockGroupOutline.of(listOf(pos), shape = { now.getShape(level, it) })
        }
        return area
    }
}
