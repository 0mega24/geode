package dev.omega24.geode.module.menu

import dev.omega24.geode.core.Dates
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.TabList
import dev.omega24.geode.game.Times
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.Cards
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.line
import dev.omega24.geode.ui.components.plate
import net.minecraft.world.item.ItemStack

/** Your stats as you saw them last, in the tab list of another island or in the menu of slot 9. */
object SeenStats {
    var rows = emptyList<CardRow>()
        private set
    var at = 0L
        private set

    /** The block "Stats" of the tab list, which you choose in Hypixel's `/widget`. */
    fun of(tab: TabList) = tab
        .section("Stats")
        ?.lines
        .orEmpty()
        .map(CardRow::of)

    fun read(tab: TabList) = keep(of(tab))

    fun read(menu: List<ItemStack>) {
        val lore = menu.firstOrNull { it.plainName == "Stats & Equipment" }?.lore ?: return
        keep(Notes.stats(lore).map { (name, value) -> CardRow("§f$name", "§b$value") })
    }

    private fun keep(new: List<CardRow>) {
        if (new.isEmpty()) return
        rows = new
        at = Dates.now()
    }
}

/** Your stats and your pet, for the side of the inventory. Each opens its own menu. */
class Vitals {
    private val pet = Cards.shortPet(ScreenTextReader.tab)
    private val now = SeenStats.of(ScreenTextReader.tab)
    private val isKnown = now.isNotEmpty() || SeenStats.rows.isNotEmpty()

    /** Hypixel has one tab list for each island, and a full one leaves the stats out even when they are on. */
    private val stats = when {
        now.isNotEmpty() -> now
        !isKnown -> HINT
        else -> SeenStats.rows.take(most()) + CardRow("§8seen", age())
    }.take(most() + 1)

    private fun most() = if (pet.isEmpty()) MOST else MOST - PET

    private fun age(): String {
        val age = Times.write((Dates.now() - SeenStats.at) / MINUTE * MINUTE)
        return if (age == "0s") "§8just now" else "§8$age ago"
    }

    fun StyledComponents.content(): Box {
        val command = if (isKnown) "/stats" else "/sbmenu"
        val all = plate(rows(stats.map { row(it) }), press = Press(click = { Chats.send(command) }))
        return groups(*(listOf(all) + listOfNotNull(pet())).toTypedArray())
    }

    private fun StyledComponents.pet(): Box? {
        val head = pet.firstOrNull() ?: return null
        val press = Press(click = { Chats.send("/pets") })
        val text = LineText(head.left, head.right, share = head.meter.takeIf { it >= 0 })
        return rows(listOf(line(head.icon, text, press = press)) + pet.drop(1).map { inset(row(it)) })
    }

    private fun StyledComponents.row(row: CardRow) =
        if (row.right.isEmpty()) row(row.left) else ends(row(row.left), row(row.right))

    private companion object {
        const val MINUTE = 60_000L

        /** So many lines are as high as the slots beside them, and a pet takes the room of so many. */
        const val MOST = 14
        const val PET = 4

        /** The menu of slot 9 has them too, so nobody has to change the tab list. */
        val HINT =
            listOf("§fStats", "§7Open the SkyBlock", "§7menu once, then", "§7they stand here").map { CardRow(it) }
    }
}
