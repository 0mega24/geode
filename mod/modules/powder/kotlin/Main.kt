package dev.omega24.geode.module.powder

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.Tally
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.ListPart
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show
import java.util.Locale

/** The powder that you get, the chests that you open and what was in them. */
class Main : Module() {
    override val page = SettingsPage.MINING
    override val title = "Powder tracker"

    private val chests = Chests()
    private val powder = Tally()

    override fun Scope.start() {
        lateinit var card: Card
        val view = setting("view", "Totals or per hour", "both", VIEWS) { card.read() }
        val gains = switch("powder", "Powder you get") { card.read() }
        val opened = switch("chests", "Chests opened") { card.read() }
        val most = setting("loot", "Kinds of loot at most", 5, Kind.Number(0..20)) { card.read() }
        val without = setting("without", "Loot to leave out", "", LEFT_OUT) { card.read() }
        val keeps by switch("keeps", "Stays when you stop mining", false)
        card = Card {
            val out = LEFT_OUT.split(without.value).map(String::lowercase)
            val numbers = (if (gains.value) powder(view.value) else emptyList()) +
                if (opened.value) opened(view.value) else emptyList()
            val loot = chests.loot.filter { it.name.lowercase() !in out }.take(most.value)
            listOf(numbers, loot.map { CardRow("§${it.color}${it.name}", "§f" + look.number(it.count)) })
        }
        Session.gained.listen {
            if (!it.name.endsWith(POWDER) || Session.isPaused) return@listen
            powder.add(it.name, it.amount, Dates.now())
            card.read()
        }
        Chats.heard.listen { if (!Session.isPaused && chests.read(it.plain, it.coded, Dates.now())) card.read() }
        GameEvents.tick.listen {
            if (Session.isPaused) {
                powder.rest()
                chests.rest()
            }
            val now = Dates.now()
            val isBusy = !powder.isIdle(now) || !chests.isIdle(now)
            card.isWanted = (keeps || isBusy) && MINES.containsMatchIn(Boards.place.island)
        }
        Theme.changed.listen { card.read() }
        val help = "all that you got from powder chests; new starts again"
        command("loot", help, { if (it.isEmpty()) listOf("new") else emptyList() }) { word ->
            if (word == "new") {
                powder.clear()
                chests.clear()
                card.read()
                "§7The powder tracker starts again"
            } else {
                list()
            }
        }
        show(card)
    }

    private fun Card.powder(view: String) =
        powder.names().map {
            row("§7${it.removeSuffix(POWDER)}", powder.total(it), powder.perHour(powder.total(it)), view)
        }

    private fun Card.opened(view: String) =
        if (chests.count > 0) listOf(row("§7Chests", chests.count, chests.perHour, view)) else emptyList()

    private fun list(): String {
        val numbers = powder.names().map { it to powder.total(it) } + ("Chests" to chests.count)
        val all = numbers.filter { it.second > 0 }.map { (name, count) -> "§f$name §7%,.0f".format(Locale.ROOT, count) }
        return (all + chests.loot.map { it.text }).joinToString("\n").ifEmpty { "§7No powder and no chest yet" }
    }

    private companion object {
        const val POWDER = " powder"
        val VIEWS = Kind.Choice(listOf("both", "hour", "total"))
        val LEFT_OUT = ListSetting("Add an item")
        val MINES by HypixelValues.pattern("islands.mining")
    }
}

/** [make] gives the groups of rows. */
private class Card(private val make: Card.() -> List<List<CardRow>>) : ListPart("powder", Zone.NOTES, 4) {
    override val comes get() = super.comes + (Style.NUMBERS to "short")
    override var lines = emptyList<CardRow>()
        private set
    var isWanted = false
    override val hasMenuChoice get() = true
    override val inMenus get() = false
    override val visible get() = isWanted && super.visible

    fun read() {
        val groups = make().filter { it.isNotEmpty() }
        lines = if (groups.isEmpty()) emptyList() else listOf(CardRow("§dPowder")) + apart(groups)
    }

    private fun apart(groups: List<List<CardRow>>) = groups.flatMap { listOf(CardRow.SPACE) + it }.drop(1)

    /** [hour] is null while there is too little time to say it. */
    fun row(name: String, total: Double, hour: Double?, view: String): CardRow {
        val hourly = hour?.let { "${look.number(it)}/h" }
        return CardRow(
            name,
            when (view) {
                "total" -> "§f" + look.number(total)
                "hour" -> "§f" + (hourly ?: "-")
                else -> "§f" + look.number(total) + hourly?.let { " §8$it" }.orEmpty()
            },
        )
    }
}
