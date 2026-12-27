package dev.omega24.geode.test

import com.mojang.authlib.GameProfile
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.SimpleContainer
import net.minecraft.world.SimpleMenuProvider
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.item.component.ItemLore
import net.minecraft.world.level.GameType
import net.minecraft.world.level.ItemLike
import net.minecraft.world.scores.DisplaySlot
import net.minecraft.world.scores.ScoreHolder
import net.minecraft.world.scores.criteria.ObjectiveCriteria
import java.util.EnumSet
import java.util.UUID

/** Sends the same kind of data as Hypixel from a local world, so no account and no server is needed. */
class FakeSkyBlock(private val context: ClientGameTestContext, private val world: TestSingleplayerContext) {
    fun sidebar(vararg lines: String) =
        server { server ->
            val board = server.scoreboard
            board.getObjective(SIDEBAR)?.let(board::removeObjective)
            val shown =
                board
                    .addObjective(
                        SIDEBAR,
                        ObjectiveCriteria.DUMMY,
                        Component.literal("§e§lSKYBLOCK"),
                        ObjectiveCriteria.RenderType.INTEGER,
                        true,
                        null,
                    )
            lines.forEachIndexed { i, line ->
                val score = board.getOrCreatePlayerScore(ScoreHolder.forNameOnly("line$i"), shown)
                score.set(lines.size - i)
                score.display(Component.literal(line))
            }
            board.setDisplayObjective(DisplaySlot.SIDEBAR, shown)
        }

    /** Fills the whole list, as Hypixel does. */
    fun tab(vararg lines: String) {
        val actions = EnumSet.allOf(ClientboundPlayerInfoUpdatePacket.Action::class.java)
        actions -= ClientboundPlayerInfoUpdatePacket.Action.INITIALIZE_CHAT
        val entries =
            List(80) { lines.getOrElse(it) { "" } }.mapIndexed { i, line ->
                val name = "!A-%02d".format(i)
                val id = UUID.nameUUIDFromBytes(name.toByteArray())
                ClientboundPlayerInfoUpdatePacket
                    .Entry(
                        id,
                        GameProfile(id, name),
                        true,
                        1,
                        GameType.SURVIVAL,
                        Component.literal(line),
                        true,
                        1000 - i,
                        null,
                    )
            }
        val packet = ClientboundPlayerInfoUpdatePacket(actions, emptyList())
        // The game only builds this packet from real players; Hypixel fills it with lines of text.
        ClientboundPlayerInfoUpdatePacket::class.java
            .getDeclaredField("entries")
            .apply { isAccessible = true }
            .set(packet, entries)
        send(packet)
    }

    fun chat(line: String) = player { it.sendSystemMessage(Component.literal(line)) }

    fun actionBar(line: String) = player { it.sendOverlayMessage(Component.literal(line)) }

    fun menu(title: String, items: Map<Int, ItemStack>) =
        player {
            val chest = SimpleContainer(54)
            items.forEach(chest::setItem)
            it
                .openMenu(
                    SimpleMenuProvider(
                        { id, inventory, _ -> ChestMenu.sixRows(id, inventory, chest) },
                        Component.literal(title),
                    ),
                )
        }

    fun give(slot: Int, stack: ItemStack) = player { it.inventory.setItem(slot, stack) }

    /** Holds the item in this hotbar slot. */
    fun select(slot: Int) = send(ClientboundSetHeldSlotPacket(slot))

    fun level(level: Int, progress: Float) = send(ClientboundSetExperiencePacket(progress, 0, level))

    fun send(packet: Packet<*>) = player { it.connection.send(packet) }

    private fun player(run: (ServerPlayer) -> Unit) = server { run(it.playerList.players.first()) }

    private fun server(run: (MinecraftServer) -> Unit) {
        world.server.runOnServer<RuntimeException>(run)
        context.waitTicks(3)
    }

    companion object {
        private const val SIDEBAR = "SBScoreboard"

        /** An item with the hidden data that Hypixel puts on it. */
        fun item(base: ItemLike, id: String, name: String, vararg lore: String, more: CompoundTag.() -> Unit = {}) =
            ItemStack(base).apply {
                if (lore.isNotEmpty()) set(DataComponents.LORE, ItemLore(lore.map(Component::literal)))
                set(DataComponents.CUSTOM_NAME, Component.literal(name))
                set(DataComponents.CUSTOM_DATA, CustomData.of(CompoundTag().apply { putString("id", id) }.apply(more)))
            }
    }
}

/** Waits by the clock too, because ticks run faster than files and other threads. */
fun waitFor(context: ClientGameTestContext, done: () -> Boolean) {
    repeat(100) {
        context.waitTick()
        if (context.computeOnClient<Boolean, RuntimeException> { done() }) return
        Thread.sleep(100)
    }
    error("nothing changed in 10 seconds")
}

/** False in a speed run, and when `-Ponly=<test>` asks for another test. */
fun FabricClientGameTest.isWanted() =
    System.getProperty("geode.bench") == null &&
        System.getProperty("geode.only").let { it == null || it == javaClass.simpleName }
