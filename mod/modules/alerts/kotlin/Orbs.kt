package dev.omega24.geode.module.alerts

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.Mobs.mobs
import dev.omega24.geode.game.Weight
import net.minecraft.client.Minecraft

/** What you put down and what helps all around it. The names and how far they reach are from SkyHanni (LGPL-2.1). */
private val REACH = mapOf(
    "Radiant" to 18,
    "Mana Flux" to 18,
    "Overflux" to 18,
    "Plasmaflux" to 20,
    "Golemheart Lantern" to 30,
    "Mithril Lantern" to 30,
    "Titanium Lantern" to 30,
    "Glacite Lantern" to 30,
    "Will-o'-wisp" to 30,
    "Black Hole" to 20,
    "Umberella" to 30,
)
private val TIME = Regex("""^(.+) (\d+)s$""")
private val CODE = Regex("§.")
private const val SOON = 5

/** Tells once for each of them. Only while one that is as good is not beside it. */
fun Scope.orbs(weight: () -> Weight) {
    val told = HashSet<Int>()
    mobs {
        if (weight() == Weight.OFF) return@mobs
        val player = Minecraft.getInstance().player ?: return@mobs
        val near = Mobs.stands.mapNotNull { (stand, text) ->
            val (name, seconds) = TIME.find(text.replace(CODE, ""))?.destructured ?: return@mapNotNull null
            val reach = REACH[name] ?: return@mapNotNull null
            if (stand.distanceTo(player) > reach) null else Triple(stand.id, name, seconds.toInt())
        }
        told.retainAll(near.map { it.first }.toSet())
        for ((id, name, seconds) in near) {
            if (seconds > SOON || near.any { it.second == name && it.third > SOON }) continue
            if (told.add(id)) Alerts.raise("§e$name §fruns out in ${seconds}s", weight())
        }
    }
}
