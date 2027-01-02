package dev.omega24.geode.module.recorder

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.mojang.serialization.JsonOps
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Privacy
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.bossBars
import dev.omega24.geode.game.plain
import dev.omega24.geode.game.skyId
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientboundBossEventPacket
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket
import net.minecraft.network.protocol.game.ClientboundTabListPacket
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.sin

/**
 * Saves what the server sends while you play, for the fake SkyBlock and its tests. It only listens.
 * Chat of other players is left out, and [Privacy] hides who they are.
 */
class Main : Module() {
    override val onByDefault get() = false
    override val commands = listOf("note")

    private lateinit var tape: Tape
    private lateinit var privacy: Privacy
    private var paused = false
    private var ticks = 0
    private var menuChangedAt = 0

    override fun Scope.start() {
        val game = Minecraft.getInstance()
        privacy = Privacy(game.user.name)
        tape =
            Tape(
                dataDir.resolve("recordings"),
                Dates.local().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")),
            )
        onStop(tape::close)
        tape.write("start") { addProperty("version", ScreenTextReader.version) }

        val pauseKey by setting("pauseKey", "key.keyboard.f9", Kind.Key)
        GameEvents.key.listen { if (it == pauseKey) paused = !paused }
        command("note", "add a note to the recording and save the next minute") { words ->
            tape.write("note") { addProperty("text", words) }
            tape.liftLimits()
            "Note added. Saving the next minute"
        }

        GameEvents.packet.listen { if (!paused) packet(it) }
        val wantsPackets by switch("packets")
        val packets = Packets(tape, privacy)
        GameEvents.packet.listen { if (!paused && wantsPackets) packets.read(it) }
        dungeon()
        var all = 0
        GameEvents.tick.listen {
            if (++all % MINUTE != 0) return@listen
            packets.flush()
            tape.counts()
        }
        onStop(packets::flush)
        Boards.placeChanged.listen {
            tape.write("place") {
                addProperty("island", it.island)
                addProperty("area", it.area)
            }
        }
        Boards.sidebarChanged.listen { if (!paused) lines("sidebar", it, 12) }
        Boards.tabChanged.listen {
            game.player
                ?.connection
                ?.onlinePlayers
                ?.forEach { p -> privacy.online(p.profile.name()) }
            if (!paused) lines("tab", it, 6)
        }
        GameEvents.tick.listen { if (!paused) tick(it) }
        GameEvents.hud.listen { mark(it, game) }
    }

    private fun Scope.dungeon() {
        val dungeon = DungeonTape(tape)
        val isInside = { !paused && Boards.place.island == "Catacombs" }
        GameEvents.packet.listen { if (it is ClientboundMapItemDataPacket && isInside()) dungeon.map(it) }
        GameEvents.tick.listen { if (isInside()) dungeon.tick(it) }
        GameEvents.world.listen { dungeon.leave() }
    }

    private fun packet(packet: Packet<*>) {
        when (packet) {
            is ClientboundSystemChatPacket -> {
                if (packet.overlay()) text("actionbar", packet.content(), 25) else chat(packet.content())
            }

            is ClientboundSetActionBarTextPacket -> {
                text("actionbar", packet.text(), 25)
            }

            is ClientboundSetTitleTextPacket -> {
                text("title", packet.text(), 20)
            }

            is ClientboundSetSubtitleTextPacket -> {
                text("subtitle", packet.text(), 20)
            }

            is ClientboundTabListPacket -> {
                text("header", packet.header(), 5)
                text("footer", packet.footer(), 5)
            }

            is ClientboundBossEventPacket -> {
                bossDirty = true
            }

            is ClientboundContainerSetContentPacket, is ClientboundContainerSetSlotPacket -> {
                menuChangedAt = ticks
            }

            is ClientboundSoundPacket -> {
                val name = packet.sound.registeredName
                if (tape.wants("sound", "$name ${Boards.place.area}", 6)) {
                    tape.write("sound") {
                        addProperty("name", name)
                        addProperty("pitch", packet.pitch)
                        addProperty("volume", packet.volume)
                        addProperty("area", Boards.place.area)
                    }
                }
            }

            is ClientboundLevelParticlesPacket -> {
                val name = BuiltInRegistries.PARTICLE_TYPE.getKey(packet.particle().type).toString()
                if (tape.wants("particle", "$name ${Boards.place.area}", 6)) {
                    tape.write("particle") {
                        addProperty("name", name)
                        addProperty("packet", packet.toString())
                        addProperty("area", Boards.place.area)
                    }
                }
            }
        }
    }

    private var bossDirty = false

    /** Every change of it is saved: that is how a menu that shows the wrong thing first is found. */
    private var shown: Screen? = null

    private fun chat(message: Component) {
        val line = message.plain
        privacy.learn(line)
        if (privacy.isChat(line)) tape.wants("player chat", "", 0) else text("chat", message, Int.MAX_VALUE)
    }

    private fun text(kind: String, text: Component, limit: Int) {
        if (text.string.isBlank() || !tape.wants(kind, privacy.hide(text.plain), limit)) return
        val json = json(text)
        tape.write(kind) {
            addProperty("area", Boards.place.area)
            addProperty("plain", privacy.hide(text.plain))
            add("text", privacy.hide(json))
        }
    }

    private fun lines(kind: String, lines: List<Component>, limit: Int) {
        lines.forEach { privacy.learn(it.plain) }
        val hidden = lines.map { privacy.hide(it.plain) }
        if (!tape.wants(kind, hidden.joinToString("\n"), limit)) return
        val json = JsonArray().also { out -> lines.forEach { out.add(privacy.hide(json(it))) } }
        tape.write(kind) {
            add("plain", JsonArray().also { out -> hidden.forEach(out::add) })
            add("lines", json)
        }
    }

    private fun tick(game: Minecraft) {
        ticks++
        val screen = game.gui.screen()
        if (screen !== shown) {
            shown = screen
            tape.write("screen") {
                addProperty("name", screen?.javaClass?.simpleName)
                addProperty("title", screen?.let { privacy.hide(it.title.plain) })
            }
        }
        if (menuChangedAt > 0 && ticks - menuChangedAt >= 5) {
            // Hypixel fills a menu over several ticks, so it is read once it is quiet.
            menuChangedAt = 0
            menu(game)
        }
        if (bossDirty) {
            bossDirty = false
            game.bossBars.forEach { text("boss", it, 20) }
        }
        mobs(game)
        gems(game)
    }

    private fun menu(game: Minecraft) {
        val player = game.player ?: return
        val screen = game.gui.screen() as? AbstractContainerScreen<*>
        if (screen != null && screen.menu !is InventoryMenu) {
            val title = privacy.hide(screen.title.plain)
            val items = screen.menu.slots
                .filter { it.container !is Inventory }
                .map { it.item }
            items(game, "menu", title, items, 5)
        }
        items(game, "inventory", "", player.inventory.toList(), 8)
    }

    private fun items(game: Minecraft, kind: String, title: String, items: List<ItemStack>, limit: Int) {
        val names = items.joinToString("|") { if (it.isEmpty) "" else it.hoverName.string }
        if (!tape.wants(kind, "$title $names", 1) || !tape.wants(kind, title, limit)) return
        val ops = (game.level ?: return).registryAccess().createSerializationContext(JsonOps.INSTANCE)
        // The stacks are copied here because the game keeps changing them while the writer works.
        val copies = items.map(ItemStack::copy)
        copies.filterNot { it.isEmpty }.forEach { privacy.learn(it.hoverName.plain) }
        val area = Boards.place.area
        tape.write(kind) {
            addProperty("title", title)
            addProperty("area", area)
            val encoded = copies.map {
                ItemStack.OPTIONAL_CODEC
                    .encodeStart(ops, it)
                    .result()
                    .orElse(null)
            }
            add("items", JsonArray().also { out -> encoded.forEach { out.add(it?.let(privacy::hide)) } })
        }
    }

    /** Each tick takes its share of them, and each of them has its turn once in [MOB_TICKS]. */
    private fun mobs(game: Minecraft) {
        val player = game.player ?: return
        for (entity in (game.level ?: return).entitiesForRendering()) {
            if ((entity.id + ticks) % MOB_TICKS != 0 || entity === player ||
                entity.distanceToSqr(player) > MOB_RANGE * MOB_RANGE
            ) {
                continue
            }
            when (entity) {
                is ItemEntity -> thing("ground", entity.item)
                is ArmorStand -> EquipmentSlot.entries.forEach { thing("stand", entity.getItemBySlot(it)) }
            }
            if (entity !is LivingEntity) continue
            // Hypixel's own NPCs have an id of version 2; people have version 4.
            if (entity is Player && entity.uuid.version() == 4) continue
            val name = entity.customName?.let { privacy.hide(it.plain) }.orEmpty()
            val type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.type).toString()
            if (!tape.wants("mob", "$type $name ${Boards.place.area}", 2)) continue
            val text = entity.customName?.let { privacy.hide(json(it)) }
            tape.write("mob") {
                addProperty("type", type)
                addProperty("name", name)
                add("text", text)
                addProperty("invisible", entity.isInvisible)
                addProperty("inView", player.hasLineOfSight(entity))
                addProperty("area", Boards.place.area)
            }
        }
    }

    /** An item that lies around, or that an armor stand shows. */
    private fun thing(where: String, stack: ItemStack) {
        if (stack.isEmpty) return
        val name = privacy.hide(stack.hoverName.plain)
        if (!tape.wants("thing", "$where $name ${stack.skyId}", 2)) return
        tape.write("thing") {
            addProperty("where", where)
            addProperty("name", name)
            addProperty("id", stack.skyId)
            addProperty("item", BuiltInRegistries.ITEM.getKey(stack.item).toString())
            addProperty("area", Boards.place.area)
        }
    }

    /**
     * Looks along a fan of lines from the eye, so only gems that you could see yourself are saved. One fan takes
     * [GEM_TICKS], with a share of the lines in each of them.
     */
    private fun gems(game: Minecraft) {
        val player = game.player ?: return
        val level = game.level ?: return
        val eye = player.eyePosition
        val part = ticks % GEM_TICKS
        for (i in part until GEM_RAYS step GEM_TICKS) {
            val spread = GEM_VIEW * Math.sqrt((i + 0.5) / GEM_RAYS)
            val turn = i * 2.399963 + ticks - part
            val look =
                Vec3
                    .directionFromRotation(
                        player.xRot + (sin(turn) * spread).toFloat(),
                        player.yRot + (cos(turn) * spread).toFloat(),
                    )
            val hit =
                level
                    .clip(
                        ClipContext(
                            eye,
                            eye.add(look.scale(GEM_RANGE)),
                            ClipContext.Block.OUTLINE,
                            ClipContext.Fluid.NONE,
                            player,
                        ),
                    )
            if (hit.type != HitResult.Type.BLOCK) continue
            val block = BuiltInRegistries.BLOCK.getKey(level.getBlockState(hit.blockPos).block).path
            if (!block.endsWith("stained_glass") && !block.endsWith("stained_glass_pane")) continue
            val at = hit.blockPos
            // Letters, because digits do not count as a difference.
            if (!tape.wants(
                    "gem",
                    at
                        .asLong()
                        .toString()
                        .map { 'a' + (it.code and 15) }
                        .joinToString(""),
                    1,
                )
            ) {
                continue
            }
            tape.write("gem") {
                addProperty("block", block)
                add("at", JsonArray().apply { listOf(at.x, at.y, at.z).forEach(::add) })
                addProperty("area", Boards.place.area)
            }
        }
    }

    private fun mark(graphics: GuiGraphicsExtractor, game: Minecraft) {
        if (paused) graphics.text(game.font, "Recorder paused", 4, 4, 0xFFAAAAAA.toInt())
    }

    private fun json(text: Component): JsonElement = ComponentSerialization.CODEC
        .encodeStart(JsonOps.INSTANCE, text)
        .result()
        .orElseThrow()

    private companion object {
        const val MINUTE = 20 * 60
        const val MOB_RANGE = 40.0
        const val MOB_TICKS = 20
        const val GEM_RANGE = 40.0
        const val GEM_RAYS = 150
        const val GEM_TICKS = 10
        const val GEM_VIEW = 45.0
    }
}
