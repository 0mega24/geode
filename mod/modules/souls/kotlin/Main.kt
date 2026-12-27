package dev.omega24.geode.module.souls

import com.google.gson.JsonArray
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.Spot
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.Waypoints.waypoints
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.Vec3

/** The Fairy Souls that you do not have yet, one after the other. Places from SkyHanni-REPO (MIT). */
class Main : Module() {
    override val page = Page.WAYPOINTS
    override val title = "Fairy Souls"
    override val help = "Marks the souls that you miss and leads you to the next. /geode soul"
    override val onByDefault get() = false

    private val file = ProfileFile("souls.json")
    private val skipped = mutableSetOf<String>()
    private var missing = emptyList<Spot>()
    private var goal: Waypoint? = null
    private var isPaused = false

    private val Spot.key get() = "${at.x} ${at.y} ${at.z}"

    private fun found(): Set<String> = file.json[Routes.map ?: return emptySet()]?.asJsonArray.orEmpty()

    private fun JsonArray?.orEmpty() = this?.map { it.asString }?.toSet() ?: emptySet()

    override fun Scope.start() {
        val near by setting("near", "Mark souls that are nearer than", 48, Kind.Number(0..128, 16, " blocks"))
        val leads by switch("leads", "Show the way to the next one")
        var ticks = 0

        command("soul", "how many you have here; next, skip or reset", { if (it.isEmpty()) WORDS else emptyList() }) {
            when (it) {
                "next" -> next(true)
                "skip" -> skip()
                "reset" -> reset()
                else -> tell()
            }
        }
        Incoming.world.listen {
            missing = emptyList()
            goal = null
            isPaused = false
        }
        Incoming.tick.listen {
            if (++ticks % 10 != 0) return@listen
            val done = found()
            missing = Routes.spots(TAG).filter { it.key !in done }
            // You ended the way yourself, so it stays away until you ask for the next.
            if (goal != null && Waypoints.goal == null && missing.any { it.at == goal?.at }) isPaused = true
            if (leads && !isPaused && missing.isNotEmpty() && Waypoints.goal == null) next(false)
        }
        Chats.heard.listen { message ->
            if (message.plain == NEW || message.plain == OLD) take()
        }
        waypoints {
            val here = Minecraft.getInstance().player?.position() ?: return@waypoints emptyList()
            missing
                .filter { it.at.closerToCenterThan(here, near.toDouble()) && it.at != Waypoints.goal?.at }
                .map { Waypoint("Fairy Soul", it.at, Theme.pink) }
        }
        onStop { if (Waypoints.goal === goal) Waypoints.clear() }
    }

    /** The one that is the least to walk from here. */
    private fun next(isAsked: Boolean): String {
        val here = Minecraft.getInstance().player?.position() ?: return "§cYou are nowhere"
        if (Routes.graph == null) return "§cNo map of this island"
        if (isAsked) {
            skipped.clear()
            isPaused = false
        }
        val far = Routes.distances(here) ?: return ""
        val index = Routes.graph!!
            .spots
            .withIndex()
            .associate { it.value to it.index }
        val soul = missing.filter { it.key !in skipped }.minByOrNull { far[index.getValue(it)] }
            ?: return "§aNo soul is missing here"
        goal = Waypoints.mark("Fairy Soul", soul.at, color = Theme.pink)
        return "§7To the next §dFairy Soul"
    }

    private fun skip(): String {
        val now = missing.firstOrNull { it.at == Waypoints.goal?.at } ?: return "§cNo way to a soul is shown"
        skipped += now.key
        goal = null
        Waypoints.clear()
        return next(false)
    }

    /** Both lines come when you click one, so a soul from before Geode is known after one click too. */
    private fun take() {
        val here = Minecraft.getInstance().player?.position() ?: return
        val map = Routes.map ?: return
        val soul = Routes.spots(TAG).minByOrNull { it.at.distToCenterSqr(here) } ?: return
        if (!soul.at.closerToCenterThan(here, REACH)) return
        val all = found() + soul.key
        file.change { add(map, JsonArray().apply { all.forEach(::add) }) }
        missing = missing.filter { it !== soul }
        if (Waypoints.goal?.at == soul.at) Waypoints.clear()
    }

    private fun reset(): String {
        file.change { remove(Routes.map ?: return@change) }
        return "§7All souls of this island count as missing"
    }

    private fun tell(): String {
        val all = Routes.spots(TAG).size
        if (all == 0) return "§cNo Fairy Souls are known here"
        return "§dFairy Souls §7on this map: §f${all - missing.size}§7/§f$all\n" +
            "§8Geode learns of each when you click it, also of those that you had before"
    }

    private companion object {
        const val TAG = "fairy_soul"
        const val REACH = 10.0
        const val NEW = "SOUL! You found a Fairy Soul!"
        const val OLD = "You have already found that Fairy Soul!"
        val WORDS = listOf("next", "skip", "reset")
    }
}
