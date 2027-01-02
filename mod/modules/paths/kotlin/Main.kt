package dev.omega24.geode.module.paths

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.NamedSpot
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.PathDrawing
import dev.omega24.geode.game.PathLook
import dev.omega24.geode.game.PathStyle
import dev.omega24.geode.game.RouteUpdater
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.Waypoints.waypoints
import dev.omega24.geode.game.WorldDrawing.scenery
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos

/** The way to the place that you marked, as a line in front of you. */
class Main : Module() {
    override val help = "/geode go <place> or <x y z>"
    override val commands = listOf("commission", "emissary", "go")

    private val sameName = SameName()

    override fun Scope.start() {
        val ahead by setting("ahead", 64, Kind.Number(16..128, 16, " blocks"))
        val style by setting("style", PathStyle.LINE.word, Kind.Choice(PathStyle.entries.map { it.word }))
        val width by setting("width", 7, Kind.Number(1..10))
        val height by setting("height", "eyes", Kind.Choice(HEIGHTS.keys.toList()))
        val moves by switch("moves")
        val through by switch("through", false)
        val next by setting("next", "", Kind.Key)
        val goesOn by switch("goesOn", false)
        val signs by setting("signs", "nearest", Kind.Choice(Places.WHICH))
        val emissary by setting("emissary", "outline", Kind.Choice(Claims.LOOKS))
        val leads by switch("leads", false)
        val follow = RouteUpdater()
        val claims = Claims(part())
        claims.read(ScreenTextReader.tab)
        ScreenTextReader.tabRead.listen(claims::read)

        command(
            "commission",
            "path to your commission; repeat for the next",
            { if (it.isEmpty()) ScreenTextReader.tab.commissions.map { work -> work.name } else emptyList() },
            Work::next,
        )
        GameEvents.key.listen { if (it == next && Boards.place.inSkyBlock) Chats.tell(Work.next("")) }
        var waits = -1
        Chats.heard.listen {
            if ("Commission Complete!" !in it.plain) return@listen
            Work.finished()
            if (goesOn) waits = LATER
        }
        val places = Places()
        waypoints { places.marks }
        command("emissary", "path to the nearest emissary after a commission") { Work.toEmissary() }
        command("go", "path to a place or coordinates; stop ends it", { names(it) }) { go(it) }
        GameEvents.world.listen {
            follow.forget()
            Work.forget()
            claims.forget()
            places.forget()
        }
        GameEvents.tick.listen { game ->
            claims.tick(game, emissary, leads)
            places.tick(game, signs)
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
                if (player.tickCount % OFTEN == 0) sameName.tick(player.position())
            }
            follow.tick(game, Waypoints.goal?.at, ahead)
            Waypoints.walk = follow.left
        }
        onStop {
            Waypoints.walk = null
            Work.forget()
            claims.forget()
        }
        scenery {
            val route = follow.route ?: return@scenery
            val color = Waypoints.goal?.color ?: return@scenery
            val look = PathLook(
                color,
                ahead.toDouble(),
                width.toFloat(),
                moves,
                through,
                HEIGHTS.getValue(height),
            )
            PathDrawing(this, PathStyle.entries.first { it.word == style }, look)
                .draw(follow.here, route.points, follow.next, route.end)
        }
    }

    private fun known() = Routes.spots().filter { it.name.isNotEmpty() && it.tags.any(TAGS::contains) }

    /** Words are typed one by one, so only what can come next is offered. */
    private fun names(typed: List<String>): List<String> {
        val start = typed.joinToString("") { "$it " }
        return known()
            .map(::name)
            .filter { it.startsWith(start, ignoreCase = true) }
            .map { it.drop(start.length).substringBefore(' ') }
            .distinct() + if (typed.isEmpty()) listOf("stop") else emptyList()
    }

    private fun go(text: String): String {
        if (text == "stop" || text.isEmpty()) {
            Waypoints.clear()
            return "§7No path shown"
        }
        if (Boards.place.island.isEmpty()) return "§cOnly in SkyBlock"
        val name = coordinates(text)?.let { Waypoints.mark("${it.x} ${it.y} ${it.z}", it, untilThere = true).name }
            ?: search(text)
            ?: return "§cUnknown place on this island. §7Or use coordinates: /geode go 10 70 -20"
        return "§7To §f$name§7. /geode go stop ends it"
    }

    private fun coordinates(text: String): BlockPos? {
        val numbers = text.split(' ', ',').filter { it.isNotEmpty() }.map { it.toIntOrNull() ?: return null }
        return if (numbers.size == 3) BlockPos(numbers[0], numbers[1], numbers[2]) else null
    }

    /** The whole name first, then a part of it; of more than one, the one that is the least to walk. */
    private fun search(text: String): String? {
        val all = known()
        val found = all
            .filter { name(it).equals(text, ignoreCase = true) }
            .ifEmpty { all.filter { name(it).contains(text, ignoreCase = true) } }
        return sameName.lead(found, Minecraft.getInstance().player?.position() ?: return null)
    }

    companion object {
        fun name(spot: NamedSpot) = spot.name.plain

        /** Blocks above the ground. Exactly at your eyes a line is only a dot, so it is a little below them. */
        private val HEIGHTS = linkedMapOf("eyes" to 1.35, "waist" to 1.0, "ground" to 0.12)
        private const val ARRIVED = 3.0
        private const val LATER = 60
        private const val OFTEN = 40
        private val TAGS = setOf(
            *arrayOf("npc", "area", "small_area", "poi", "warp", "slayer"),
            *arrayOf("crimson_miniboss", "grind_mobs", "grind_ores", "grind_crops"),
        )
    }
}
