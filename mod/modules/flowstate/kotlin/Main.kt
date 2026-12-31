package dev.omega24.geode.module.flowstate

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.MixinEvents
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.hidden
import dev.omega24.geode.game.packet
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.ListPart
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket
import net.minecraft.world.item.ItemStack
import java.util.Locale

/** The streak of the enchantment Flowstate: blocks, speed, time left and the best one of this profile. */
class Main : Module() {
    override val page = SettingsPage.MINING
    override val title = "Flowstate streak"

    private val streak = Streak()
    private val breaks = Breaks(Dates::now) { if (level > 0) streak.add(it, Dates.now()) }
    private val file = ProfileFile("flowstate.json")
    private var held: ItemStack? = null

    /** Of the enchantment on the tool in the hand; 0 without it. */
    private var level = 0
    private val isHere get() = MINES.matches(Boards.place.island)
    private val best get() = file.json[BEST]?.asInt ?: 0

    override fun Scope.start() {
        val time by switch("time", "Time until it ends")
        val speed by switch("speed", "Mining Speed from it")
        val record by switch("best", "Best streak")
        val tells by switch("tell", "New best streak in chat")
        val idle by switch("idle", "Show while not mining", false)
        val card = Card()

        fun end() {
            val old = best
            val blocks = streak.end()
            if (blocks <= old) return
            file.change { addProperty(BEST, blocks) }
            // A best that never had the full speed is no news.
            if (tells && old > Streak.FULL) {
                Chats.tell("§dNew best Flowstate streak: §f%,d §7(%,d more)".format(Locale.ROOT, blocks, blocks - old))
            }
        }
        packet<ClientboundSoundPacket> {
            if (isHere) {
                breaks.sound(
                    it.sound
                        .value()
                        .location()
                        .path,
                    it.pitch,
                    BlockPos.containing(it.x, it.y, it.z),
                )
            }
        }
        MixinEvents.blockSaid.listen {
            val me = Minecraft.getInstance().player ?: return@listen
            if (isHere && it.at.closerToCenterThan(me.position(), REACH)) breaks.change(it)
        }
        MixinEvents.sent.listen {
            if (it !is ServerboundPlayerActionPacket || !isHere) return@listen
            if (it.action != ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK) return@listen
            val level = Minecraft.getInstance().level ?: return@listen
            breaks.click(it.pos.immutable(), level.getBlockState(it.pos).block)
        }
        Chats.heard.listen { if (isHere) breaks.hear(it.plain.trim()) }
        GameEvents.world.listen {
            breaks.clear()
            end()
        }
        onStop(::end)
        GameEvents.tick.listen { game ->
            look(game.player?.mainHandItem)
            breaks.tick()
            val left = streak.left(Dates.now())
            if (left == 0L && streak.blocks > 0) end()
            val isShown = isHere && level > 0 && (left > 0 || idle)
            card.set(if (isShown) rows(left, time, speed, record) else emptyList())
        }
        Theme.changed.listen { card.set(emptyList()) }
        show(card)
    }

    /** The server makes a new stack for each block that a drill breaks, and only then there is something to read. */
    private fun look(now: ItemStack?) {
        if (now === held) return
        held = now
        level = now?.hidden?.getCompoundOrEmpty("enchantments")?.getIntOr("ultimate_flowstate", 0) ?: 0
    }

    private fun rows(left: Long, time: Boolean, speed: Boolean, record: Boolean): List<String> {
        val blocks = streak.blocks
        val isFull = blocks >= Streak.FULL
        return listOfNotNull(
            "§dFlowstate|" + if (time && left > 0) "%s%.1fs".format(Locale.ROOT, color(left), left / 1000.0) else "",
            "§7Streak|" + if (isFull) "§a%,d".format(Locale.ROOT, blocks) else "§e$blocks§8/${Streak.FULL}",
            "§7Mining Speed|§6+%,d".format(Locale.ROOT, streak.speed(level)).takeIf { speed },
            "§7Best|§d%,d".format(Locale.ROOT, maxOf(best, blocks)).takeIf { record && maxOf(best, blocks) > 0 },
        )
    }

    private fun color(left: Long) = when {
        left < HURRY -> "§c"
        left < SOON -> "§e"
        else -> "§a"
    }

    private companion object {
        const val BEST = "best"
        const val REACH = 7.0
        const val HURRY = 2_000
        const val SOON = 6_000
        val MINES by HypixelValues.pattern("islands.own_mining")
    }
}

private class Card : ListPart("flowstate", Zone.NOTES, 3) {
    private var shown = emptyList<String>()
    override var lines = emptyList<CardRow>()
        private set
    override val hasMenuChoice get() = true
    override val inMenus get() = false

    fun set(rows: List<String>) {
        if (rows == shown) return
        shown = rows
        lines = rows.map { CardRow(it.substringBefore('|'), it.substringAfter('|')) }
    }
}
