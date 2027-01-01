package dev.omega24.geode.module.beams

import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.plainName
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.abs

/** A text in the world that turns to you: where its middle is, and half of its size in blocks. */
class Tag(val at: Vec3, val wide: Double, val high: Double) {
    /** Whether the two touch for one who stands at [eye]. The way you look does not matter, so no name blinks as you turn. */
    fun touches(other: Tag, eye: Vec3): Boolean {
        val way = at.subtract(eye)
        val far = way.length()
        val ahead = way.normalize()
        val right = Vec3(-ahead.z, 0.0, ahead.x).normalize()
        val up = right.cross(ahead)
        val theirs = other.at.subtract(eye)
        val along = theirs.dot(ahead)
        if (along <= 0) return false
        return abs(theirs.dot(right)) / along < wide / far + other.wide / along &&
            abs(theirs.dot(up)) / along < high / far + other.high / along
    }

    companion object {
        /** Those with room, the nearest first. */
        fun <T> free(all: List<T>, eye: Vec3, tag: (T) -> Tag): List<T> {
            val taken = ArrayList<Tag>()
            return all
                .map { it to tag(it) }
                .sortedBy { it.second.at.distanceToSqr(eye) }
                .filter { (_, one) -> taken.none { it.touches(one, eye) }.also { if (it) taken += one } }
                .map { it.first }
        }
    }
}

/** The boxes and names of items that lie around. What is known is made in the tick, a frame only draws it. */
class Labels(private val look: Look) {
    interface Look {
        val hasBox: Boolean
        val hasName: Boolean
        val least: Int

        /** As in [Brush.text]. */
        val size: Float
    }

    private class Lying(val entity: ItemEntity, val stack: ItemStack, val color: Int, val rank: Int, val name: String) {
        val wide = Minecraft.getInstance().font.width(name)
        var isSeen = false

        fun above(part: Float): Vec3 = entity.getPosition(part).add(0.0, ABOVE, 0.0)
    }

    private var all = emptyList<Lying>()
    private var named = emptyList<Lying>()

    fun forget() {
        all = emptyList()
        named = emptyList()
    }

    /** Looks for items in one tick of five, and in each tick whether you see a fifth of them. */
    fun tick(game: Minecraft) {
        val player = game.player ?: return forget()
        val turn = player.tickCount % TURNS
        if (turn == 0) all = find(game)
        for (one in all) if (one.entity.id % TURNS == turn) one.isSeen = Mobs.canSee(one.entity)
        named = if (!look.hasName) {
            emptyList()
        } else {
            val pixel = look.size / TEXT
            Tag.free(all.filter { it.isSeen && !it.entity.isRemoved }, player.eyePosition) {
                Tag(it.above(1f), (it.wide / 2 + GAP) * pixel, LINE / 2 * pixel)
            }
        }
    }

    private fun find(game: Minecraft): List<Lying> {
        val player = game.player ?: return emptyList()
        val old = all.associateBy { it.entity }
        return game.level
            ?.entitiesForRendering()
            ?.filterIsInstance<ItemEntity>()
            ?.filter { !it.item.isEmpty && !it.isCustomNameVisible && it.distanceToSqr(player) < FAR * FAR }
            ?.map { entity -> old[entity]?.takeIf { it.stack === entity.item } ?: read(entity) }
            ?.filter { it.rank >= look.least }
            .orEmpty()
    }

    private fun read(entity: ItemEntity): Lying {
        val stack = entity.item
        val rarity = Rarity.of(stack) ?: Rarity.COMMON
        val count = if (stack.count > 1) " §7x${stack.count}" else ""
        return Lying(entity, stack, rarity.color or OPAQUE, rarity.ordinal, stack.plainName + count)
    }

    fun draw(brush: Brush) {
        val part = brush.game.deltaTracker.getGameTimeDeltaPartialTick(true)
        if (look.hasBox) {
            for (one in all) {
                if (!one.isSeen || one.entity.isRemoved) continue
                brush.box(AROUND.move(one.entity.getPosition(part)), one.color, EDGE, INSIDE)
            }
        }
        for (one in named) {
            if (!one.entity.isRemoved) {
                brush
                    .text(one.name, one.above(part), look.size, color = one.color)
            }
        }
    }

    private companion object {
        const val TURNS = 5
        const val FAR = 32.0
        const val OPAQUE = 0xFF shl 24

        /** Blocks: how far above its feet the name is, and the box around it, in which it goes up and down. */
        const val ABOVE = 0.95
        val AROUND = AABB(-0.25, 0.0, -0.25, 0.25, 0.6, 0.25)
        const val EDGE = 2f
        const val INSIDE = 0.1f

        /** Pixels of the text: how many are a block at size 1, how high it is, and what is free at its sides. */
        const val TEXT = 16.0
        const val LINE = 11.0
        const val GAP = 3
    }
}
