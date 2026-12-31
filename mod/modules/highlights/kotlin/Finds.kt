package dev.omega24.geode.module.highlights

import dev.omega24.geode.core.Dates
import dev.omega24.geode.game.BlockGroupOutline
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.VisibleBlocks
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks

/** Blocks worth a line around them, near you and in plain sight: one side touches air and nothing is in between. */
class Finds {
    enum class What { TITANIUM, MUSHROOM, TREASURE, CARPET }

    private val sparks = HashMap<BlockPos, Long>()

    var seen = emptyMap<BlockPos, What>()
        private set

    /** All of one kind, joined where they touch. */
    var areas = emptyMap<What, BlockGroupOutline>()
        private set

    fun clear() {
        sparks.clear()
        seen = emptyMap()
        areas = emptyMap()
    }

    /** Glowing mushrooms are plain ones with particles, after GlowingMushrooms of Skyblocker (LGPL-3.0). */
    fun hear(packet: Packet<*>) {
        if (packet !is ClientboundLevelParticlesPacket || Boards.place.area != "Glowing Mushroom Cave") return
        if (packet.particle().type != ParticleTypes.ENTITY_EFFECT) return
        sparks[BlockPos.containing(packet.x(), packet.y(), packet.z())] = Dates.now()
    }

    fun look(game: Minecraft, wants: (What) -> Boolean) {
        val level = game.level ?: return
        val player = game.player ?: return
        val found = HashMap<BlockPos, What>()
        val island = Boards.place.island
        if (wants(What.TITANIUM) && (island == "Dwarven Mines" || island == "Mineshaft")) {
            VisibleBlocks
                .near(level, player.blockPosition(), FAR) { it.block === Blocks.POLISHED_DIORITE }
                .forEach { found[it] = What.TITANIUM }
        }
        if (wants(What.MUSHROOM)) {
            val now = Dates.now()
            sparks.values.removeIf { now - it > GLOWS }
            for (pos in sparks.keys) {
                val block = level.getBlockState(pos).block
                if (block === Blocks.RED_MUSHROOM || block === Blocks.BROWN_MUSHROOM) found[pos] = What.MUSHROOM
            }
        }
        // Hypixel hides them in the veins. Those in houses lie on no mithril, so nothing else tells them apart.
        if (wants(What.CARPET) && island == "Dwarven Mines") {
            VisibleBlocks
                .near(level, player.blockPosition(), FAR) { VisibleBlocks.isStuck(it) }
                .filter { at -> AROUND.any { level.getBlockState(at.offset(it)).block in MITHRIL } }
                .forEach { found[it] = What.CARPET }
        }
        if (wants(What.TREASURE) && Boards.place.area == "Glacial Cave") {
            for (stand in level.entitiesForRendering()) {
                if (stand !is ArmorStand || !holdsTreasure(stand)) continue
                val pos = stand.blockPosition().above(2)
                if (level.getBlockState(pos).block.let { it === Blocks.ICE || it === Blocks.PACKED_ICE }) {
                    found[pos] = What.TREASURE
                }
            }
        }
        val new = found.entries
            .filter { it.key.distSqr(player.blockPosition()) < FAR * FAR }
            .sortedBy { it.key.distSqr(player.blockPosition()) }
            // For each kind, so that many carpets hide no titanium.
            .groupBy { it.value }
            .values
            .flatMap { it.take(MOST) }
            .filter { VisibleBlocks.isSeen(level, player, it.key) }
            .associate { it.key to it.value }
        if (new == seen) return
        seen = new
        areas = new.values.toSet().associateWith { what ->
            BlockGroupOutline.of(level, new.filterValues { it == what }.keys)
        }
    }

    /** A stand in the ice wears it and nothing else; after FrozenTreasureHighlighter of SkyHanni (LGPL-2.1). */
    private fun holdsTreasure(stand: ArmorStand): Boolean {
        val worn = EquipmentSlot.entries.map(stand::getItemBySlot).filterNot { it.isEmpty }
        val treasure = stand.getItemBySlot(EquipmentSlot.HEAD)
        return worn.size == 1 && !treasure.isEmpty && !treasure.isHead
    }

    private val ItemStack.isHead get() = item === Items.PLAYER_HEAD && hoverName.string.endsWith("Head")

    companion object {
        private const val FAR = 20
        private const val MOST = 60
        private const val GLOWS = 5000
        private val AROUND = BlockPos.betweenClosed(-1, -1, -1, 1, 1, 1).map { it.immutable() }

        /** By name, because nothing about these blocks says mithril; from PickobulusHelper of Skyblocker (LGPL-3.0). */
        private val MITHRIL by lazy {
            setOf(
                Blocks.PRISMARINE,
                Blocks.PRISMARINE_BRICKS,
                Blocks.DARK_PRISMARINE,
                Blocks.WOOL.lightBlue(),
                Blocks.WOOL.gray(),
                Blocks.DYED_TERRACOTTA.cyan(),
            )
        }
    }
}
