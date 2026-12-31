package dev.omega24.geode.module.souls

import com.google.gson.JsonArray
import com.google.gson.JsonParser
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.NamedSpot
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.FilledMenu
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Location
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.Waypoints.waypoints
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3

/** One sort of soul: its name and what the chat says when you click one, for the first time or again. */
private class Souls(val name: String, val new: String, val old: String, val reach: Double)

/** The souls that you do not have yet, one after the other. Places from SkyHanni-REPO (MIT). */
class Main : Module() {
    override val title = "Fairy and Enigma Souls"
    override val help = "/geode soul"
    override val onByDefault get() = false

    private val file = ProfileFile("souls.json")
    private val skipped = mutableSetOf<String>()
    private var missing = emptyList<NamedSpot>()
    private var goal: Waypoint? = null
    private var isPaused = false

    /** What you pointed at in your last click, and when: its answer comes late, and in the air you are elsewhere then. */
    private var clicked: Pair<Vec3, Long>? = null

    /** The Rift has Enigma Souls only, and its map does not know all of them. */
    private val enigmas by lazy {
        val file = Main::class.java.getResourceAsStream("/enigma-souls.json")!!
        val areas = file
            .bufferedReader()
            .use(JsonParser::parseReader)
            .asJsonObject["areas"]
            .asJsonObject
        areas.entrySet().flatMap { it.value.asJsonArray }.map { it.asJsonObject }.map { soul ->
            val (x, y, z) = soul["position"].asString.split(':').map(String::toInt)
            NamedSpot(soul["name"].asString, emptySet(), BlockPos(x, y, z))
        }
    }
    private val souls get() = if (Routes.map == RIFT) ENIGMA else FAIRY

    private fun all() = if (Routes.map == RIFT) enigmas else Routes.spots(TAG)

    private fun name(soul: NamedSpot) = soul.name.takeIf { Routes.map == RIFT } ?: souls.name

    private val NamedSpot.key get() = "${at.x} ${at.y} ${at.z}"

    private fun found(): Set<String> = file.json[Routes.map ?: return emptySet()]?.asJsonArray.orEmpty()

    private fun JsonArray?.orEmpty() = this?.map { it.asString }?.toSet() ?: emptySet()

    override fun Scope.start() {
        val near by setting("near", "Mark souls closer than", 48, Kind.Number(0..128, 16, " blocks"))
        val leads by switch("leads", "Path to the next soul")
        var ticks = 0

        command("soul", "how many you have here; next, skip or reset", { if (it.isEmpty()) WORDS else emptyList() }) {
            when (it) {
                "next" -> next(true)
                "skip" -> skip()
                "reset" -> reset()
                else -> tell()
            }
        }
        GameEvents.world.listen {
            missing = emptyList()
            goal = null
            isPaused = false
        }
        Menus.filled.listen(::read)
        GameEvents.tick.listen { game ->
            if (game.options.keyUse.isDown || game.options.keyAttack.isDown) {
                game.hitResult?.takeIf { it.type != HitResult.Type.MISS }?.let { clicked = it.location to Dates.now() }
            }
            if (++ticks % 10 != 0) return@listen
            val done = found()
            missing = if (ALL in done) emptyList() else all().filter { it.key !in done }
            // You ended the way yourself, so it stays away until you ask for the next.
            if (goal != null && Waypoints.goal == null && missing.any { it.at == goal?.at }) isPaused = true
            if (leads && !isPaused && missing.isNotEmpty() && Waypoints.goal == null) next(false)
        }
        Chats.heard.listen { message ->
            val line = message.plain.trim()
            if (line == souls.new || line == souls.old) take()
        }
        waypoints {
            val here = Minecraft.getInstance().player?.position() ?: return@waypoints emptyList()
            missing
                .filter { it.at.closerToCenterThan(here, near.toDouble()) && it.at != Waypoints.goal?.at }
                .map { Waypoint(name(it), it.at, Theme.pink) }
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
        val graph = Routes.graph!!

        // A soul that is not on the map is as far as the place beside it.
        fun walk(soul: NamedSpot): Double {
            val at = Vec3.atCenterOf(soul.at)
            val beside = graph.nearest(at, 1).first()
            return far[beside] + Vec3.atCenterOf(graph.spots[beside].at).distanceTo(at)
        }
        val soul = missing.filter { it.key !in skipped }.minByOrNull(::walk)
            ?: return "§aNo soul is missing here"
        goal = Waypoints.mark(name(soul), soul.at, color = Theme.pink)
        return "§7To the next §d${souls.name}"
    }

    private fun skip(): String {
        val now = missing.firstOrNull { it.at == Waypoints.goal?.at } ?: return "§cNo way to a soul is shown"
        skipped += now.key
        goal = null
        Waypoints.clear()
        return next(false)
    }

    /** A guide menu tells what you had before Geode. */
    private fun read(menu: FilledMenu) {
        val entries = Guide.entries(menu)
        for (map in Guide.complete(menu.title, entries).mapNotNull { Routes.fileOf(Location(it)) }) {
            save(map, file.json[map]?.asJsonArray.orEmpty() + ALL)
        }
        val known = Guide.enigmas(menu.title, entries).ifEmpty { return }
        val (have, missing) = enigmas.filter { it.name in known }.partition { known.getValue(it.name) }
        save(RIFT, file.json[RIFT]?.asJsonArray.orEmpty() + have.map { it.key } - missing.map { it.key }.toSet())
    }

    private fun save(map: String, keys: Set<String>) {
        if (keys == file.json[map]?.asJsonArray.orEmpty()) return
        file.change { add(map, JsonArray().apply { keys.forEach(::add) }) }
    }

    /** Both lines come when you click one, so a soul from before Geode is known after one click too. */
    private fun take() {
        val here = clicked?.takeIf { Dates.now() - it.second < ANSWER }?.first
            ?: Minecraft.getInstance().player?.position() ?: return
        val map = Routes.map ?: return
        val soul = all().minByOrNull { it.at.distToCenterSqr(here) } ?: return
        if (!soul.at.closerToCenterThan(here, souls.reach)) return
        save(map, found() + soul.key)
        missing = missing.filter { it !== soul }
        if (Waypoints.goal?.at == soul.at) Waypoints.clear()
    }

    private fun reset(): String {
        file.change { remove(Routes.map ?: return@change) }
        return "§7All souls of this island count as missing"
    }

    private fun tell(): String {
        val all = all().size
        if (all == 0) return "§cNo souls are known here"
        return "§d${souls.name}s §7on this map: §f${all - missing.size}§7/§f$all\n" +
            "§8Geode learns of each when you click it, and of those that you had before from Hypixel's guide menus"
    }

    private companion object {
        const val TAG = "fairy_soul"
        const val RIFT = "the_rift"

        /** Stands among the places of a map on which none is missing. */
        const val ALL = "all"
        const val ANSWER = 3_000L
        val FAIRY = Souls(
            "Fairy Soul",
            "SOUL! You found a Fairy Soul!",
            "You have already found that Fairy Soul!",
            10.0,
        )

        // Two of them are only six blocks apart. The lines are from SkyHanni (LGPL-2.1).
        val ENIGMA = Souls(
            "Enigma Soul",
            "SOUL! You unlocked an Enigma Soul!",
            "You have already found that Enigma Soul!",
            8.0,
        )
        val WORDS = listOf("next", "skip", "reset")
    }
}
