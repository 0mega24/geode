package dev.omega24.geode.module.glacite

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Times
import dev.omega24.geode.game.Waypoints.waypoints
import dev.omega24.geode.game.Weight
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.NoteCard
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.approach
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft
import net.minecraft.util.Util

/** The Glacite Tunnels and the Mineshafts: ice on the screen while you get cold, corpses, times and pity. */
class Main : Module() {
    override val page = SettingsPage.MINING
    override val title = "Glacite and mineshafts"

    private val cold = Cold(Dates::now)
    private var ice = 0f
    private var last = 0L
    private val book = Book()
    private val seen = Seen()
    private var stay: Stay? = null
    private var shaft = ""
    private val isInside get() = Boards.place.island == "Mineshaft"

    override fun Scope.start() {
        val tell by setting("cold", "You get cold", Weight.BIG.word, Weight.KIND)
        val limit by setting("limit", "Tell me at this cold", 50, Kind.Number(5..95, 5))
        Boards.sidebarChanged.listen { lines ->
            if (cold.read(lines.map { it.plain }, limit)) {
                Alerts.raise("§bYour cold is at ${cold.degrees}", Weight.of(tell))
            }
            stay?.cold(cold.degrees, Dates.now())
        }
        Chats.heard.listen { cold.hear(it.plain) }
        GameEvents.world.listen { cold.clear() }
        freeze()
        visit()
        show(card())
        command("mineshafts", "your mineshafts and corpses, and what was in them") { book.list() }
    }

    private fun Scope.freeze() {
        val shows by switch("ice", "Ice on the screen when cold")
        val from by setting("from", "Ice starts at this cold", 25, Kind.Number(0..95, 5))
        val most by setting("most", "Strongest ice", 100, Kind.Number(10..100, 10, "%"))
        look(WorldRenderTweaks::ice) {
            val now = Util.getNanos()
            val seconds = ((now - last) / 1e9f).coerceIn(0f, LONGEST)
            last = now
            val wanted = if (shows) (cold.degrees - from).coerceAtLeast(0) / (100f - from) * most / 100 else 0f
            ice = approach(ice, wanted, seconds, RATE)
            ice
        }
    }

    /** From the moment you come in until the world changes. */
    private fun Scope.visit() {
        val entry by setting("entry", "Which mineshaft you are in", Weight.SMALL.word, Weight.KIND)
        val signs by switch("signs", "Signs at corpses you saw")

        fun leave() {
            stay = null
            seen.clear()
            book.close()
        }
        GameEvents.world.listen { leave() }
        onStop(::leave)
        Boards.settled.listen {
            if (stay != null || !isInside) return@listen
            shaft = Shaft.read(Boards.sidebar.map { it.plain }) ?: return@listen
            stay = Stay(Dates.now())
            Alerts.raise("$shaft §fmineshaft, ${book.enter(shaft, Dates.now())}", Weight.of(entry))
        }
        GameEvents.tick.listen { if (signs && isInside) seen.look(it) }
        Chats.heard.listen { message ->
            if (!isInside) return@listen
            val corpse = book.read(message.plain, message.coded) ?: return@listen
            Minecraft.getInstance().player?.let { seen.open(corpse, it.position()) }
        }
        waypoints { if (signs) seen.signs else emptyList() }
    }

    private fun Scope.card(): NoteCard {
        val corpses by switch("corpses", "Corpses, open and in all")
        val time by switch("time", "Time until the entrance caves in, then how long you are there")
        val frozen by switch("frozen", "Time until you freeze")
        val pity by switch("pity", "Pity for the next mineshaft")
        val warns by setting("caveSoon", "The entrance caves in soon", Weight.SMALL.word, Weight.KIND)
        val card = NoteCard("glacite", 5)
        var second = 0L

        fun inside(stay: Stay, now: Long): List<String> {
            val entrance = stay.entrance(now)
            if (stay.isClosing(now)) {
                Alerts.raise("§eThe entrance caves in in ${Times.write(entrance)}", Weight.of(warns))
            }
            val all = if (corpses) Corpse.read(Boards.tab.map { it.plain }) else emptyMap()
            val stays =
                if (entrance >
                    0
                ) {
                    "§7Entrance|§e${Times.write(entrance)}"
                } else {
                    "§7Here for|§f${Times.write(stay.time(now))}"
                }
            return all.map { (corpse, count) -> corpse.row(count.first, count.second) } + listOfNotNull(
                stays.takeIf { time },
                stay.freezes(now)?.takeIf { frozen }?.let { "§7Frozen in|§b${Times.write(it)}" },
            )
        }
        GameEvents.tick.listen {
            val now = Dates.now()
            if (now / SECOND == second) return@listen
            second = now / SECOND
            val rows = stay?.let { inside(it, now) } ?: if (pity) outside(now) else emptyList()
            card.set(if (rows.isEmpty()) rows else listOf("§bMineshaft|" + if (stay == null) "" else shaft) + rows)
        }
        Theme.changed.listen { card.set(emptyList()) }
        return card
    }

    private fun outside(now: Long): List<String> {
        if (!TUNNELS.matches(Boards.place.area)) return emptyList()
        val (have, need) = Boards.tab.firstNotNullOfOrNull { PITY.find(it.plain) }?.destructured ?: return emptyList()
        return listOfNotNull("§7Pity|§f$have§8/$need", book.since(now)?.let { "§7Last one|§f${Times.write(it)} ago" })
    }

    private fun Corpse.row(open: Int, all: Int) = "§$color$title|" + if (open == all) "§aopen" else "§f$open§8/$all"

    private companion object {
        /** A frame after a break is not a jump. */
        const val LONGEST = 0.1f
        const val RATE = 3f
        const val SECOND = 1000
        val TUNNELS by HypixelValues.pattern("islands.glacite")
        val PITY by HypixelValues.pattern("mining.pity")
    }
}
