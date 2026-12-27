package dev.omega24.geode.module.waypoints

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.core.log
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.Waypoints.waypoints
import net.minecraft.client.Minecraft
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult

/** Places of your own, in groups that you can share. */
class Main : Module() {
    override val page = Page.WAYPOINTS
    override val title = "My waypoints"
    override val help = "Your own places in groups, also from Skyblocker, Skytils and Coleweight. /geode waypoint"

    private lateinit var groups: Groups

    /** The group that `add` puts places in, and where you are in each group with an order. */
    private var chosen: String? = null
    private val turns = HashMap<String, Int>()
    private var shown = emptyList<Waypoint>()

    private val island get() = Boards.place.island
    private val here get() = groups.all.filter { it.island == island }

    override fun Scope.start() {
        groups = Groups(dataDir.resolve("waypoints.json"))
        val arrive by setting(
            "arrive",
            "In a group with an order, you are there at",
            5,
            Kind.Number(2..10, 1, " blocks"),
        )
        val through by switch("through", "See them through blocks")
        var ticks = 0

        command("waypoint", "your own places on this island", ::next) { run(it) }
        Incoming.world.listen {
            turns.clear()
            shown = emptyList()
        }
        Incoming.tick.listen { game ->
            if (++ticks % 4 != 0) return@listen
            if (!Boards.place.inSkyBlock || groups.all.isEmpty()) {
                shown = emptyList()
                return@listen
            }
            for (group in here) if (group.shown && group.ordered) step(group, arrive)
            shown = here.filter { it.shown }.flatMap(::show).filter { through || sees(game, it) }
        }
        waypoints { shown }
    }

    private fun show(group: Group): List<Waypoint> {
        val points = if (group.ordered && group.points.isNotEmpty()) {
            val turn = (turns[group.name] ?: 0) % group.points.size
            listOf(group.points[turn], group.points[(turn + 1) % group.points.size]).distinct()
        } else {
            group.points
        }
        return points.map { Waypoint(it.name, it.at, it.color ?: group.color) }
    }

    private fun step(group: Group, arrive: Int) {
        val at = Minecraft.getInstance().player?.position() ?: return
        val turn = (turns[group.name] ?: 0) % group.points.size.coerceAtLeast(1)
        val point = group.points.getOrNull(turn) ?: return
        if (point.at.closerToCenterThan(at, arrive.toDouble())) turns[group.name] = (turn + 1) % group.points.size
    }

    private fun sees(game: Minecraft, waypoint: Waypoint): Boolean {
        val player = game.player ?: return false
        val clip = ClipContext(
            player.eyePosition,
            waypoint.middle,
            ClipContext.Block.VISUAL,
            ClipContext.Fluid.NONE,
            player,
        )
        val hit = player.level().clip(clip)
        return hit.type == HitResult.Type.MISS || hit.blockPos == waypoint.at
    }

    private fun next(typed: List<String>): List<String> {
        val start = typed.drop(1).joinToString("") { "$it " }

        fun words(names: List<String>) = names
            .filter { it.startsWith(start, ignoreCase = true) }
            .map { it.drop(start.length).substringBefore(' ') }
            .distinct()
        return when (typed.firstOrNull()) {
            null -> WORDS
            "remove", "go" -> words(here.flatMap { it.points }.map { it.name })
            "color" -> words(here.map { it.name }) + COLORS.keys
            "group", "show", "hide", "delete", "order", "export" -> words(here.map { it.name })
            else -> emptyList()
        }
    }

    private fun run(line: String): String {
        if (island.isEmpty()) return "§cOnly in SkyBlock"
        val rest = line.substringAfter(' ', "").trim()
        return when (line.substringBefore(' ')) {
            "" -> list()
            "add" -> add(rest)
            "remove" -> remove(rest)
            "go" -> go(rest)
            "group" -> choose(rest)
            "show" -> change(rest) { it.copy(shown = true) }
            "hide" -> change(rest) { it.copy(shown = false) }
            "order" -> change(rest) { it.copy(ordered = !it.ordered) }
            "color" -> color(rest)
            "delete" -> delete(rest)
            "import" -> import()
            "export" -> export(rest)
            else -> "§cUnknown. §7One of: ${WORDS.joinToString()}"
        }
    }

    private fun list(): String {
        if (here.isEmpty()) return "§7No places here. §f/geode waypoint add <name>§7 makes one where you stand"
        return here.joinToString("\n") { group ->
            val notes = listOfNotNull(
                "hidden".takeIf { !group.shown },
                "in order".takeIf { group.ordered },
                "new places go here".takeIf { group.name == target() },
            )
            "§f${group.name} §7${group.points.size} places" +
                if (notes.isEmpty()) "" else notes.joinToString(", ", " §8")
        }
    }

    private fun target() = chosen?.takeIf { name -> here.any { it.name == name } } ?: here.firstOrNull()?.name

    private fun find(name: String) = here.firstOrNull { it.name.equals(name, ignoreCase = true) }

    private fun saved(done: Boolean, answer: String) =
        if (done) answer else "§cwaypoints.json could not be read, so nothing is changed. See the log"

    private fun change(name: String, change: (Group) -> Group): String {
        val group = find(name) ?: return "§cNo group $name here"
        val new = change(group)
        val state = listOf(if (new.shown) "shown" else "hidden", if (new.ordered) "in order" else "all at once")
        val done = groups.change { all -> all.map { if (it === group) new else it } }
        return saved(done, "§f${group.name}§7: ${state.joinToString()}")
    }

    private fun add(name: String): String {
        val at = Minecraft.getInstance().player?.blockPosition() ?: return "§cYou are nowhere"
        if (target() == null) choose("My places").takeIf { it.startsWith("§c") }?.let { return it }
        val group = find(target()!!)!!
        val point = Point(name.ifEmpty { "${group.points.size + 1}" }, at)
        val done = groups.change { all -> all.map { if (it === group) it.copy(points = it.points + point) else it } }
        return saved(done, "§f${point.name} §7is in §f${group.name}")
    }

    private fun remove(name: String): String {
        val group = here
            .sortedByDescending { it.name == target() }
            .firstOrNull { group -> group.points.any { it.name.equals(name, ignoreCase = true) } }
            ?: return "§cNo place $name here"
        val point = group.points.last { it.name.equals(name, ignoreCase = true) }
        val done = groups.change { all -> all.map { if (it === group) it.copy(points = it.points - point) else it } }
        return saved(done, "§f${point.name} §7is gone from §f${group.name}")
    }

    private fun go(name: String): String {
        val point = here.flatMap { it.points }.firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: return "§cNo place $name here"
        Waypoints.mark(point.name, point.at, untilThere = true)
        return "§7To §f${point.name}§7. /geode go stop ends it"
    }

    private fun choose(name: String): String {
        if (name.isEmpty()) return "§cWhich group?"
        val known = find(name)
        chosen = known?.name ?: name
        if (known != null) return "§7New places go to §f${known.name}"
        return saved(groups.change { it + Group(name, island) }, "§7Made §f$name§7; new places go there")
    }

    private fun color(rest: String): String {
        val color =
            COLORS[rest.substringAfterLast(' ').lowercase()] ?: return "§cA colour of: ${COLORS.keys.joinToString()}"
        return change(rest.substringBeforeLast(' ')) { group ->
            group.copy(color = color, points = group.points.map { it.copy(color = null) })
        }
    }

    private fun delete(name: String): String {
        val group = find(name) ?: return "§cNo group $name here"
        // The way back for a mistake.
        copy(Formats.write(listOf(group)))
        val done = groups.change { all -> all.filter { it !== group } }
        return saved(
            done,
            "§f${group.name} §7is gone. It is in your clipboard: §f/geode waypoint import§7 brings it back",
        )
    }

    private fun import(): String {
        val new = try {
            Formats.read(Minecraft.getInstance().keyboardHandler.clipboard, island)
        } catch (e: Exception) {
            log.info("The clipboard has no waypoints: {}", e.message)
            return "§cNo waypoints in your clipboard. §7Copy the text of Skyblocker, Skytils or Coleweight first"
        }
        val done = groups.change { all ->
            new.fold(all) { sum, group -> sum + group.copy(name = free(group, sum)) }
        }
        val elsewhere = new.map { it.island }.filter { it != island }.distinct()
        return saved(
            done,
            "§7Added §f${new.sumOf { it.points.size }} places §7in ${new.size} groups" +
                if (elsewhere.isEmpty()) "" else ", also for ${elsewhere.joinToString()}",
        )
    }

    /** Never replaces a group that you have. */
    private fun free(group: Group, all: List<Group>): String {
        val names = all.filter { it.island == group.island }.map { it.name.lowercase() }
        if (group.name.lowercase() !in names) return group.name
        return generateSequence(2) { it + 1 }.map { "${group.name} $it" }.first { it.lowercase() !in names }
    }

    private fun export(name: String): String {
        val out = if (name.isEmpty()) here else listOf(find(name) ?: return "§cNo group $name here")
        if (out.isEmpty()) return "§cNo places here"
        copy(Formats.write(out))
        return "§f${out.sumOf { it.points.size }} places §7are in your clipboard, for Geode and Skyblocker"
    }

    private fun copy(text: String) {
        Minecraft.getInstance().keyboardHandler.clipboard = text
    }

    private companion object {
        val WORDS = listOf(
            "add",
            "remove",
            "go",
            "group",
            "show",
            "hide",
            "order",
            "color",
            "delete",
            "import",
            "export",
        )
        val COLORS = mapOf(
            "aqua" to Group.AQUA,
            "green" to 0x8EF08E,
            "yellow" to 0xFFE97A,
            "orange" to 0xFFB84D,
            "red" to 0xFF7474,
            "pink" to 0xFF8CF5,
            "purple" to 0xC88CFF,
            "blue" to 0x86A8FF,
            "white" to 0xFFFFFF,
        )
    }
}
