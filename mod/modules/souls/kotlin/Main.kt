package dev.omega24.geode.module.souls

import com.google.gson.JsonParser
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.NamedSpot
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.FilledMenu
import dev.omega24.geode.game.FoundSouls
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Message
import dev.omega24.geode.game.Progress
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.SeenCounts
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.Waypoints.waypoints
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3

/** One sort of soul: its name and what the chat says when you click one, for the first time or again. */
private class Souls(val name: String, val new: String, val old: String, val reach: Double)

/** The souls that you do not have yet, one after the other. Places from SkyHanni-REPO (MIT). */
class Main : Module() {
    override val help = "/geode soul"
    override val commands = listOf("soul")
    override val onByDefault get() = false
    override val screen: (Screen?) -> Screen get() = { SoulsScreen(counts, enigmas.size, it) }

    private val counts = SoulCounts()
    private val skipped = mutableSetOf<String>()
    private var missing = emptyList<NamedSpot>()
    private var goal: Waypoint? = null
    private var isPaused = false
    private var heard: Message? = null

    /** When you clicked the soul that the way led to; 0 once the answer came. */
    private var usedAt = 0L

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

    private fun found(): Set<String> = counts.of(Routes.map ?: return emptySet())

    override fun Scope.start() {
        val near by setting("near", 48, Kind.Number(0..128, 16, " blocks"))
        val leads by switch("leads")
        var ticks = 0

        val help = "souls found here; all islands, next, skip or reset"
        command("soul", help, { if (it.isEmpty()) WORDS else emptyList() }) {
            when (it) {
                "all" -> open()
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
            usedAt = 0
            count()
        }
        Menus.filled.listen(::read)
        GameEvents.tick.listen { game ->
            if (game.options.keyUse.isDown || game.options.keyAttack.isDown) {
                game.hitResult?.takeIf { it.type != HitResult.Type.MISS }?.let { clicked = it.location to Dates.now() }
            }
            if (++ticks % 10 != 0) return@listen
            val done = found()
            missing = if (SoulCounts.ALL in done) emptyList() else all().filter { it.key !in done }
            follow()
            if (leads && Waypoints.goal == null && isNextDue()) next(false)
        }
        GameEvents.usedBlock.listen { at -> if (goal?.at?.closerThan(at, 2.0) == true) use() }
        Chats.heard.listen(::hear)
        FoundSouls.count = { message ->
            hear(message)
            Routes.map?.let { counts.here(it, all().size) }
        }
        onStop { FoundSouls.count = { null } }
        waypoints {
            val here = Minecraft.getInstance().player?.position() ?: return@waypoints emptyList()
            missing
                .filter { it.at.closerToCenterThan(here, near.toDouble()) && it.at != Waypoints.goal?.at }
                .map { Waypoint(name(it), it.at, Theme.pink) }
        }
        onStop { goal?.let(Waypoints::clear) }
    }

    /**
     * You ended the way to a soul yourself, so it stays away until you ask for the next. After a click on the soul, or
     * the end of another way, there is none that you ended.
     */
    private fun follow() {
        val now = Waypoints.goal
        if (now != null) {
            goal = now.takeIf { mark -> missing.any { it.at == mark.at } }
        } else if (missing.any { it.at == goal?.at }) {
            isPaused = true
        }
    }

    /** The click took the goal away. The answer says whether this soul is done, or else it is the next one again. */
    private fun use() {
        goal = null
        usedAt = Dates.now()
    }

    private fun isNextDue() = !isPaused && missing.isNotEmpty() && Dates.now() - usedAt >= ANSWER

    /** The one that is the least to walk from here. */
    private fun next(isAsked: Boolean): String {
        val here = Minecraft.getInstance().player?.position() ?: return "§cLocation unknown"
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
        val now = missing.firstOrNull { it.at == Waypoints.goal?.at } ?: return "§cNo path to a soul shown"
        skipped += now.key
        goal = null
        Waypoints.clear()
        return next(false)
    }

    /** A guide menu tells what you had before Geode. */
    private fun read(menu: FilledMenu) {
        val entries = Guide.entries(menu)
        for (found in Guide.fairies(menu.title, entries)) counts.read(found.island, found.have, found.most)
        count()
        val known = Guide.enigmas(menu.title, entries).ifEmpty { return }
        val (have, missing) = enigmas.filter { it.name in known }.partition { known.getValue(it.name) }
        counts.save(RIFT, counts.of(RIFT) + have.map { it.key } - missing.map { it.key }.toSet())
    }

    /** For a goal. */
    private fun count() {
        val sum = counts.sum ?: return
        if (SeenCounts.of(Progress.SOULS)?.count != sum) SeenCounts.see(Progress.SOULS, sum)
    }

    /** After a command the chat closes first, and would take the page with it. */
    private fun open(): String {
        val game = Minecraft.getInstance()
        game.schedule { game.gui.setScreen(screen(null)) }
        return ""
    }

    /** The chat asks for the count maybe before this module hears of the line, and it counts once. */
    private fun hear(message: Message) {
        if (message === heard) return
        heard = message
        val line = message.plain.trim()
        if (line == souls.new || line == souls.old) take(line == souls.new)
    }

    /** Both lines come when you click one, so a soul from before Geode is known after one click too. */
    private fun take(isNew: Boolean) {
        usedAt = 0
        val here = clicked?.takeIf { Dates.now() - it.second < ANSWER }?.first
            ?: Minecraft.getInstance().player?.position() ?: return
        val map = Routes.map ?: return
        val soul = all().minByOrNull { it.at.distToCenterSqr(here) } ?: return
        if (!soul.at.closerToCenterThan(here, souls.reach)) return
        counts.take(map, soul.key, isNew)
        count()
        missing = missing.filter { it !== soul }
        if (Waypoints.goal?.at == soul.at) Waypoints.clear()
    }

    private fun reset(): String {
        Routes.map?.let(counts::forget)
        return "§7All souls here marked missing"
    }

    private fun tell(): String {
        val all = all().size
        if (all == 0) return "§cNo known souls here"
        return "§d${souls.name}s §7on this map: §f${all - missing.size}§7/§f$all\n" +
            "§8Counts each soul you click, and older ones from the guide menus"
    }

    private companion object {
        const val TAG = "fairy_soul"
        const val RIFT = "the_rift"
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
        val WORDS = listOf("all", "next", "skip", "reset")
    }
}
