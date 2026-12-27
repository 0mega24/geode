package dev.omega24.geode.module.beams

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Beam
import dev.omega24.geode.game.Beams.beams
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.skyId
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.ItemStack

/** Light on things that lie around, in the colour of their rarity, as in the Loot Beams mods. */
class Main : Module() {
    override val page = Page.LOOK
    override val title = "Loot beams"
    override val help = "A beam on raffle tickets and on rare things that lie on the ground"

    override fun Scope.start() {
        val tickets by switch("tickets", "Raffle tickets")
        val least by setting("least", "Other items, from this rarity up", "legendary", LEAST)
        val height by setting("height", "Height", 4, Kind.Number(1..20, unit = " blocks"))
        var found = emptyList<Beam>()
        var ticks = 0
        Incoming.world.listen { found = emptyList() }
        Incoming.tick.listen { game ->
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
        val LEAST = Kind.Choice(listOf("common", "uncommon", "rare", "epic", "legendary", "mythic", "none"))
    }
}
