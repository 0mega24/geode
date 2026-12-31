package dev.omega24.geode.module.bars

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.skyId
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.Items

/**
 * How many bones of the Skeleton Helmet turn around you: items that ride on invisible armor stands. From SkyblockAddons
 * (LGPL-3.0).
 */
object Bones {
    /** Null without the helmet. */
    fun count(player: LocalPlayer): Int? {
        if (player.getItemBySlot(EquipmentSlot.HEAD).skyId.let { HELMET !in it }) return null
        val near = player.level().getEntitiesOfClass(ItemEntity::class.java, player.boundingBox.inflate(NEAR)) {
            val stand = it.vehicle
            stand is ArmorStand && stand.isInvisible && it.item.item == Items.BONE
        }
        return near.size.coerceAtMost(MOST)
    }

    private val HELMET by HypixelValues.pattern("items.bone_helmet")
    private const val NEAR = 8.0
    private const val MOST = 3
}
