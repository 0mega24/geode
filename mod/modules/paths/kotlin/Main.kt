package dev.omega24.geode.module.paths

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Beam
import dev.omega24.geode.game.Beams.beams
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Follow
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Look.glow
import dev.omega24.geode.game.PathLook
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.Scenery.scenery
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.Waypoints.waypoints
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos

/** The way to the place that you marked, as a line in front of you. */
class Main : Module() {
    override val page = Page.WAYPOINTS
    override val title = "Paths"
    override val help = "/geode go <place> or <x y z>"

    override fun Scope.start() {
        val ahead by setting("ahead", "Visible length", 64, Kind.Number(16..128, 16, " blocks"))
        val width by setting("width", "Line width", 7, Kind.Number(1..10))
        val height by setting("height", "Height", "eyes", Kind.Choice(HEIGHTS.keys.toList()))
        val moves by switch("moves", "Light that runs along it")
        val through by switch("through", "Through blocks", false)
        val next by setting("next", "Next commission key", "", Kind.Key)
        val goesOn by switch("goesOn", "Path to the next commission", false)
        val emissary by setting("emissary", "Emissaries while one waits", "outline", Kind.Choice(Claims.LOOKS))
        val leads by switch("leads", "Path to the nearest emissary", false)
        val follow = Follow()
        val claims = Claims()

        command(
            "commission",
            "the way to a vein in sight or the nearest place for a commission; again shows the next one",
            { if (it.isEmpty()) Stats.tab.commissions.map { work -> work.name } else emptyList() },
            Work::next,
        )
        Incoming.key.listen { if (it == next && Boards.place.inSkyBlock) Chats.tell(Work.next("")) }
        var waits = -1
        Chats.heard.listen {
            if ("Commission Complete!" !in it.plain) return@listen
            Work.finished()
            if (goesOn) waits = LATER
        }
        command("go", "shows the way to a place or to coordinates; stop ends it", { names(it) }) { go(it) }
        Incoming.world.listen {
            follow.forget()
            Work.forget()
            claims.forget()
        }
        Incoming.tick.listen { game ->
            claims.tick(game, emissary != "off", leads)
            // The tab list tells it a little later than the chat. With a way to the emissary you claim first.
            if (waits > 0) {
                waits--
            } else if (waits == 0 && !(leads && claims.isWaiting)) {
                waits = -1
                Work.next("").takeUnless { it.startsWith("§c") }?.let(Chats::tell)
            }
            val goal = Waypoints.goal
            val player = game.player
            if (player != null && goal?.untilThere == true) {
                if (player.position().closerThan(goal.middle, ARRIVED) || Work.isThere(player)) Waypoints.clear()
                Work.tick(player)
            }
            follow.tick(game, Waypoints.goal?.at, ahead)
            Waypoints.walk = follow.left
        }
        onStop {
            Waypoints.walk = null
            Work.forget()
            claims.forget()
        }
        waypoints { claims.marks() }
        glow { if (emissary in Claims.LINED && it in claims.people) Theme.green else 0 }
        beams { if (emissary == "beam") claims.people.map { Beam(it, Theme.green, BEAM) } else emptyList() }
        scenery {
            if (emissary == "claim") claims.people.forEach { text("§aClaim", it.position().add(0.0, ABOVE, 0.0)) }
        }
        scenery {
            val route = follow.route ?: return@scenery
            val color = Waypoints.goal?.color ?: return@scenery
            path(
                follow.here,
                route.points,
                follow.next,
                PathLook(color, ahead.toDouble(), width.toFloat(), moves, through, HEIGHTS.getValue(height)),
            )
        }
    }

    private fun known() = Routes.spots().filter { it.name.isNotEmpty() && it.tags.any(TAGS::contains) }

    /** Words are typed one by one, so only what can come next is offered. */
    private fun names(typed: List<String>): List<String> {
        val start = typed.joinToString("") { "$it " }
        return known()
            .map { it.name.replace(CODES, "") }
            .filter { it.startsWith(start, ignoreCase = true) }
            .map { it.drop(start.length).substringBefore(' ') }
            .distinct() + if (typed.isEmpty()) listOf("stop") else emptyList()
    }

    private fun go(text: String): String {
        if (text == "stop" || text.isEmpty()) {
            Waypoints.clear()
            return "§7No way shown"
        }
        if (Boards.place.island.isEmpty()) return "§cOnly in SkyBlock"
        val (name, at) = coordinates(text)?.let { "${it.x} ${it.y} ${it.z}" to it }
            ?: search(text)
            ?: return "§cNo place like that on this island. §7Coordinates work too: /geode go 10 70 -20"
        Waypoints.mark(name, at, untilThere = true)
        return "§7To §f$name§7. /geode go stop ends it"
    }

    private fun coordinates(text: String): BlockPos? {
        val numbers = text.split(' ', ',').filter { it.isNotEmpty() }.map { it.toIntOrNull() ?: return null }
        return if (numbers.size == 3) BlockPos(numbers[0], numbers[1], numbers[2]) else null
    }

    /** The whole name first, then a part of it; of more than one, the one that is the least to walk. */
    private fun search(text: String): Pair<String, BlockPos>? {
        val named = known().map { it.name.replace(CODES, "") to it.at }
        val found = named
            .filter { it.first.equals(text, ignoreCase = true) }
            .ifEmpty { named.filter { it.first.contains(text, ignoreCase = true) } }
        val here = Minecraft.getInstance().player?.position() ?: return null
        return found.minByOrNull { it.second.distToCenterSqr(here) }?.let { (name, at) -> name to at.below() }
    }

    private companion object {
        val CODES = Regex("§.")

        /** Blocks above the ground. Exactly at your eyes a line is only a dot, so it is a little below them. */
        val HEIGHTS = linkedMapOf("eyes" to 1.35, "waist" to 1.0, "ground" to 0.12)
        const val ARRIVED = 3.0
        const val LATER = 60

        /** Blocks: how high the light on an emissary is, and where the word stands: above his name. */
        const val BEAM = 8
        const val ABOVE = 2.9
        val TAGS =
            setOf("npc", "area", "small_area", "poi", "warp", "slayer", "crimson_miniboss", "grind_mobs", "grind_ores")
    }
}
