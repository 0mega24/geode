package dev.omega24.geode.module.souls

import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.log
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.Routes
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.PageFit
import dev.omega24.geode.ui.components.StillParts
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.line
import net.minecraft.client.gui.screens.Screen
import java.util.concurrent.CompletableFuture

/** How many souls you have on each island of this profile. */
class SoulsScreen(private val counts: SoulCounts, private val enigmas: Int, private val parent: Screen?) :
    CanvasScreen("Fairy and Enigma Souls"),
    CoversHud {
    private val page = MenuPage(
        widths = WIDTH..WIDTH,
        still = StillParts(top = { head() }),
        fit = PageFit(isFull = true),
    ) { rows(islands()) }

    override fun init() {
        if (fairies == null) {
            CompletableFuture
                .supplyAsync { Perf.work("Counting the souls of all maps", ::count) }
                .whenCompleteAsync({ all: Map<String, Int>?, error: Throwable? ->
                    if (error != null) log.error("The souls of the maps could not be counted", error)
                    fairies = all
                    page.renew()
                }, minecraft)
        }
    }

    override fun onClose() = minecraft.gui.setScreen(parent)

    override fun Canvas.draw() = page.draw(this, this@SoulsScreen)

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double) = page.wheel(amount)

    private fun StyledComponents.head(): Box {
        val all = counts.counts(fairies.orEmpty())
        val sum = if (all.isEmpty()) "" else "§f${all.sumOf { it.have }}§7/${all.sumOf { it.all }}"
        val head = headline("Fairy Souls", sum)
        if (counts.isGuideSeen) return head
        return groups(
            head,
            text("§eOpen the Fairy Souls Guide once to count the souls from before Geode", isSmall = true),
        )
    }

    private fun StyledComponents.islands(): List<Box> {
        val all = counts.counts(fairies ?: return listOf(text("§7Reading the maps")))
        val rift = counts.of(RIFT).size
        return all.map { soul(it.island, it.have, it.all, it.unknown) } +
            soul("The Rift: Enigma Souls", rift, enigmas, 0)
    }

    private fun StyledComponents.soul(name: String, have: Int, all: Int, unknown: Int): Box {
        val state = MenuItemState.DONE.takeIf { have >= all }
        val more = if (unknown > 0) " §8($unknown not on the map)" else ""
        return line(null, LineText("$name$more", "§f$have§7/$all", share = have / all.toFloat()), state)
    }

    private companion object {
        /** In pixels of the game. */
        const val WIDTH = 300
        const val RIFT = "the_rift"

        /** How many each map has; the maps never change while the game runs. */
        var fairies: Map<String, Int>? = null

        fun count() = (Routes.MAPS.values.toSet() + "glacite_tunnels").associateWith { map ->
            Routes.read(map).spots.count { "fairy_soul" in it.tags }
        }
    }
}
