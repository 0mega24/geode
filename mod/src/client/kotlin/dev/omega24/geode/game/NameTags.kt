package dev.omega24.geode.game

import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityAttachment
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/** Hypixel hangs each line over a mob or an NPC on a stand of its own, so the gaps between them have to grow too. */
object NameTags {
    /** Above one another without a gap larger than this, they are lines of one tag. Hypixel has about 0.3. */
    private const val APART = 0.6
    private const val COLUMN = 0.1
    private const val TALLEST = 8.0

    private var isPicture = false

    /** What [draw] shows is a picture on a page, and a name tag is no part of that. */
    fun without(draw: () -> Unit) {
        isPicture = true
        try {
            draw()
        } finally {
            isPicture = false
        }
    }

    /** [at] is where the tag of [entity] hangs, from its feet; the lowest line of a tag stays there. */
    fun place(entity: Entity, at: Vec3): Vec3? {
        if (isPicture) return null
        val size = WorldRenderTweaks.nameSize()
        if (size == 1f || entity !is ArmorStand) return at
        val own = entity.y + at.y
        val column = AABB(entity.x, own - TALLEST, entity.z, entity.x, own, entity.z).inflate(COLUMN, 0.0, COLUMN)
        val others = entity.level().getEntitiesOfClass(ArmorStand::class.java, column) { it.isCustomNameVisible }
        val lowest = lowest(own, others.mapNotNull(::height))
        return at.add(0.0, (own - lowest) * (size - 1), 0.0)
    }

    private fun height(stand: ArmorStand) =
        stand.attachments.getNullable(EntityAttachment.NAME_TAG, 0, stand.yRot)?.let { stand.y + it.y }

    /** Of the lines that hang together with the one at [own]. */
    internal fun lowest(own: Double, all: List<Double>) =
        all.filter { it < own }.sortedDescending().fold(own) { low, next -> if (low - next <= APART) next else low }
}
