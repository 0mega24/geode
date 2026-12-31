package dev.omega24.geode.module.glacite

import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.skyId
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.phys.Vec3

/** Signs at corpses that you had in plain sight for half a second; after CorpseFinder of SkyHanni (LGPL-2.1). */
class Seen {
    private class Find(val corpse: Corpse, val at: BlockPos) {
        var isOpen = false
    }

    private val looks = HashMap<Int, Int>()
    private val finds = LinkedHashMap<Int, Find>()
    var signs = emptyList<Waypoint>()
        private set

    /** Each tick. */
    fun look(game: Minecraft) {
        for (stand in game.level?.entitiesForRendering() ?: return) {
            if (stand is ArmorStand && stand.id !in finds) look(stand)
        }
    }

    private fun look(stand: ArmorStand) {
        val corpse = Corpse.wearing(stand.getItemBySlot(EquipmentSlot.HEAD).skyId) ?: return
        val count = if (Mobs.canSee(stand)) (looks[stand.id] ?: 0) + 1 else 0
        looks[stand.id] = count
        if (count < LOOKS) return
        finds[stand.id] = Find(corpse, stand.blockPosition())
        write()
    }

    /** The loot comes while you stand at it. */
    fun open(corpse: Corpse, feet: Vec3) {
        finds.values
            .filter { it.corpse == corpse && !it.isOpen }
            .minByOrNull { it.at.distToCenterSqr(feet) }
            ?.isOpen = true
        write()
    }

    fun clear() {
        looks.clear()
        finds.clear()
        write()
    }

    private fun write() {
        signs = finds.values.filterNot { it.isOpen }.map { Waypoint("${it.corpse.title} corpse", it.at, Theme.aqua) }
    }

    private companion object {
        const val LOOKS = 10
    }
}
