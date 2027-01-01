package dev.omega24.geode.module.beams

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Beam
import dev.omega24.geode.game.Beams.beams
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.WorldDrawing.scenery
import dev.omega24.geode.game.skyId
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.ItemStack

/** Light on things that lie around, in the colour of their rarity, as in the Loot Beams mods. And a box and a name. */
class Main : Module() {
    override val title = "Loot beams"

    override fun Scope.start() {
        val tickets by switch("tickets", "Raffle tickets")
        val least by setting("least", "From rarity", "legendary", LEAST)
        val height by setting("height", "Height", 4, Kind.Number(1..20, unit = " blocks"))
        var found = emptyList<Beam>()
        var ticks = 0
        GameEvents.world.listen { found = emptyList() }
        GameEvents.tick.listen { game ->
            if (++ticks % 5 != 0) return@listen
            found = if (!Boards.place.inSkyBlock) {
                emptyList()
            } else {
                near(game) { stack ->
                    if (stack.skyId == TICKET) {
                        Theme.green.takeIf { tickets }
                    } else {
                        Rarity
                            .of(stack)
                            ?.takeIf { least != "none" && it.ordinal >= LEAST.choices.indexOf(least) }
                            ?.color
                    }
                }.map { (entity, color) -> Beam(entity, color or 0xFF000000.toInt(), height) }
            }
        }
        beams { found }
        labels()
    }

    private fun Scope.labels() {
        val shown by setting("labels", "Box and name", "off", Kind.Choice(listOf("off", "box", "name", "both")))
        val rarity by setting("labelLeast", "Box and name from rarity", "common", LABELED)
        val percent by setting("labelSize", "Name size", 100, Kind.Number(50..300, unit = " %"))
        val labels = Labels(
            object : Labels.Look {
                override val hasBox get() = shown == "box" || shown == "both"
                override val hasName get() = shown == "name" || shown == "both"
                override val least get() = LABELED.choices.indexOf(rarity)
                override val size get() = NAME * percent / 100
            },
        )
        GameEvents.world.listen { labels.forget() }
        GameEvents.tick.listen { if (shown != "off" && Boards.place.inSkyBlock) labels.tick(it) else labels.forget() }
        scenery { labels.draw(this) }
    }

    private fun near(game: Minecraft, color: (ItemStack) -> Int?): List<Pair<Entity, Int>> {
        val player = game.player ?: return emptyList()
        val level = game.level ?: return emptyList()
        return level.entitiesForRendering().mapNotNull { entity ->
            val stack = when (entity) {
                is ItemEntity -> entity.item

                // Hypixel also lays things down on the head of an invisible stand; only tickets are looked for there.
                is ArmorStand -> entity.getItemBySlot(EquipmentSlot.HEAD).takeIf { it.skyId == TICKET }

                else -> null
            }
            if (stack == null || stack.isEmpty || entity.distanceToSqr(player) > FAR * FAR) return@mapNotNull null
            color(stack)?.let { entity to it }
        }
    }

    private companion object {
        const val TICKET = "MINING_RAFFLE_TICKET"
        const val FAR = 64.0
        const val NAME = 0.4f
        val LABELED = Kind.Choice(listOf("common", "uncommon", "rare", "epic", "legendary", "mythic"))
        val LEAST = Kind.Choice(LABELED.choices + "none")
    }
}
