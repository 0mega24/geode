package dev.omega24.geode.module.highlights

import dev.omega24.geode.game.Area
import dev.omega24.geode.game.Boards
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.tags.BlockTags
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3

/** Blocks worth a line around them, near you and in plain sight: one side touches air and nothing is in between. */
class Finds {
    enum class What { TITANIUM, MUSHROOM, TREASURE, CARPET }

    private val sparks = HashMap<BlockPos, Long>()

    var seen = emptyMap<BlockPos, What>()
        private set

    /** All of one kind, joined where they touch. */
    var areas = emptyMap<What, Area>()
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
        sparks[BlockPos.containing(packet.x(), packet.y(), packet.z())] = System.currentTimeMillis()
    }

    fun look(game: Minecraft, wants: (What) -> Boolean) {
        val level = game.level ?: return
        val player = game.player ?: return
        val found = HashMap<BlockPos, What>()
        val island = Boards.place.island
        if (wants(What.TITANIUM) && (island == "Dwarven Mines" || island == "Mineshaft")) {
            near(level, player.blockPosition()) { it.block === Blocks.POLISHED_DIORITE }
                .forEach { found[it] = What.TITANIUM }
        }
        if (wants(What.MUSHROOM)) {
            val now = System.currentTimeMillis()
            sparks.values.removeIf { now - it > GLOWS }
            for (pos in sparks.keys) {
                val block = level.getBlockState(pos).block
                if (block === Blocks.RED_MUSHROOM || block === Blocks.BROWN_MUSHROOM) found[pos] = What.MUSHROOM
            }
        }
        // Hypixel hides them in the veins. Those in houses lie on no mithril, so nothing else tells them apart.
        if (wants(What.CARPET) && island == "Dwarven Mines") {
            near(level, player.blockPosition()) { it.`is`(BlockTags.WOOL_CARPETS) }
                .filter { at -> AROUND.any { level.getBlockState(at.offset(it)).block in MITHRIL } }
                .forEach { found[it] = What.CARPET }
        }
        // After FrozenTreasuresHighlighter of NotEnoughUpdates (LGPL-3.0): a stand in the ice wears the treasure.
        if (wants(What.TREASURE) && Boards.place.area == "Glacial Cave") {
            for (stand in level.entitiesForRendering()) {
                if (stand !is ArmorStand || stand.getItemBySlot(EquipmentSlot.HEAD).isEmpty) continue
                val pos = stand.blockPosition().above()
                if (level.getBlockState(pos).block === Blocks.ICE) found[pos] = What.TREASURE
            }
        }
        val new = found.entries
            .filter { it.key.distSqr(player.blockPosition()) < FAR * FAR }
            .sortedBy { it.key.distSqr(player.blockPosition()) }
            // For each kind, so that many carpets hide no titanium.
            .groupBy { it.value }
            .values
            .flatMap { it.take(MOST) }
            .filter { isSeen(level, player, it.key) }
            .associate { it.key to it.value }
        if (new == seen) return
        seen = new
        areas = new.values.toSet().associateWith { what ->
            Area.of(level, new.filterValues { it == what }.keys)
        }
    }

    /** A part of the world of 16 blocks says at once whether it may have the block, so most are never searched. */
    private fun near(level: ClientLevel, middle: BlockPos, fits: (BlockState) -> Boolean): List<BlockPos> {
        val found = ArrayList<BlockPos>()
        SectionPos
            .betweenClosedStream(
                SectionPos.blockToSectionCoord(middle.x - FAR),
                SectionPos.blockToSectionCoord(middle.y - FAR),
                SectionPos.blockToSectionCoord(middle.z - FAR),
                SectionPos.blockToSectionCoord(middle.x + FAR),
                SectionPos.blockToSectionCoord(middle.y + FAR),
                SectionPos.blockToSectionCoord(middle.z + FAR),
            ).forEach { at ->
                val index = level.getSectionIndexFromSectionY(at.y())
                val chunk = level.getChunk(at.x(), at.z())
                if (index !in chunk.sections.indices) return@forEach
                val section = chunk.sections[index]
                if (section.hasOnlyAir() || !section.maybeHas(fits)) return@forEach
                for (y in 0..15) {
                    for (z in 0..15) {
                        for (x in 0..15) {
                            if (fits(section.getBlockState(x, y, z))) {
                                found += BlockPos(at.minBlockX() + x, at.minBlockY() + y, at.minBlockZ() + z)
                            }
                        }
                    }
                }
            }
        return found
    }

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

        /** Whether you see one of its sides from where you stand. */
        fun isSeen(level: ClientLevel, player: Player, pos: BlockPos): Boolean {
            val eye = player.eyePosition
            return Direction.entries.any { side ->
                if (level.getBlockState(pos.relative(side)).canOcclude()) return@any false
                // The middle of that side, a bit outside.
                val face = Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(side.unitVec3i).scale(0.55))
                val way = ClipContext(eye, face, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player)
                level.clip(way).type == HitResult.Type.MISS
            }
        }
    }
}
