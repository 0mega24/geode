package dev.omega24.geode.module.beams

import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.RomanLevels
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
        /** Those with room: of two that touch, the one that comes first in [all] stays. */
        fun <T> free(all: List<T>, eye: Vec3, tag: (T) -> Tag): List<T> {
            val taken = ArrayList<Tag>()
            return all.filter { one ->
                val its = tag(one)
                taken.none { it.touches(its, eye) }.also { if (it) taken += its }
            }
        }
    }
}

/**
 * The boxes and names of items that lie around. Where there is room for one the rarest has it; of those the one that
 * had it before, then the nearest. What is known is made in the tick, a frame only draws it.
 */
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
        var hasName = false

        fun above(part: Float): Vec3 = entity.getPosition(part).add(0.0, ABOVE, 0.0)
    }

    private var all = emptyList<Lying>()
    private var boxed = emptyList<Lying>()
    private var named = emptyList<Lying>()

    fun forget() {
        all = emptyList()
        boxed = emptyList()
        named = emptyList()
    }

    /** Looks for items in one tick of five, and in each tick whether you see a fifth of them. */
    fun tick(game: Minecraft) {
        val player = game.player ?: return forget()
        val turn = player.tickCount % TURNS
        if (turn == 0) all = find(game)
        for (one in all) if (one.entity.id % TURNS == turn) one.isSeen = Mobs.canSee(one.entity)
        val seen = all
            .filter { it.isSeen && !it.entity.isRemoved }
            .sortedWith(compareBy({ -it.rank }, { !it.hasName }, { it.entity.distanceToSqr(player) }))
        boxed = if (look.hasBox) apart(seen) else emptyList()
        val pixel = look.size / TEXT
        named = if (!look.hasName) {
            emptyList()
        } else {
            Tag.free(seen, player.eyePosition) {
                Tag(it.above(1f), (it.wide / 2 + GAP) * pixel, LINE / 2 * pixel)
            }
        }
        for (one in all) one.hasName = false
        for (one in named) one.hasName = true
    }

    /** Things on one spot have one box, or their faint sides would add up to a solid one. */
    private fun apart(seen: List<Lying>): List<Lying> {
        val out = ArrayList<Lying>()
        for (one in seen) if (out.none { it.entity.distanceToSqr(one.entity) < SPOT * SPOT }) out += one
        return out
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
        val name = RomanLevels.inNumbers(stack.plainName)
        return Lying(entity, stack, rarity.color or OPAQUE, rarity.ordinal, name + count)
    }

    fun draw(brush: Brush) {
        val part = brush.game.deltaTracker.getGameTimeDeltaPartialTick(true)
        for (one in boxed) {
            if (!one.entity.isRemoved) {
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
        const val SPOT = 0.25

        /** Pixels of the text: how many are a block at size 1, how high it is, and what is free at its sides. */
        const val TEXT = 16.0
        const val LINE = 11.0
        const val GAP = 3
    }
}
