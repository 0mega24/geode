package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.SettingPlaces
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext

/** Each setting that some module makes has one place in the order, and a player finds it with words of their own. */
class SettingPlacesTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            context.window(1920, 1056, 3)
            FakeSkyBlock(context, world).sidebar(" §7⏣ §bJungle Temple", PURSE, BITS)
            context.command("light off")
            find(context, listOf("gamma" to "Light and visibility"))
            context.runOnClient<RuntimeException> { Modules.all().forEach { Modules.set(it.module.id, true) } }
            find(context, WORDS)
            context.on { places() }
            context.setScreen { null }
        }
    }

    /** Folded rows stand in their Look row, and where a part stands is dragged: neither is a row of its own. */
    private fun places() {
        val failed = Modules.all().filter { it.error != null }.map { "${it.module.id}: ${it.error}" }
        check(failed.isEmpty()) { "these did not start: $failed" }
        val made = Modules.all().flatMap { info -> listOf(info.module.id) + info.settings.map { it.key } }.toSet()
        val placed = SettingPlaces.all.map { it.key }.toSet()
        val known = recorded("unplaced.txt").filter(String::isNotBlank).toSet()
        val wrong = mapOf(
            "without a place, and not in unplaced.txt" to made - placed - known,
            "in unplaced.txt, but it has a place now or is gone" to known - (made - placed),
            "in places.txt, but no module makes it" to placed - made,
        ).filterValues { it.isNotEmpty() }
        check(wrong.isEmpty()) { wrong.map { (what, keys) -> "$what:\n${keys.joinToString("\n")}" }.joinToString("\n") }
    }

    /** A module that is off has made no settings, so there its own name stands in the list. */
    private fun find(context: ClientGameTestContext, table: List<Pair<String, String>>) {
        for ((words, row) in table) {
            context.setScreen(::SettingsScreen)
            context.input.typeChars(words)
            context.settle()
            check(row in Fits.all(context)) { "'$words' does not find '$row'" }
            context.input.pressKey(InputConstants.KEY_ESCAPE)
        }
    }

    private companion object {
        /** What a player types, and what the row is called today. First the six tasks of the sketch. */
        val WORDS = listOf(
            "fuel" to "Drill fuel",
            "F5" to "Front view with F5",
            "coopadd" to "Confirm /coopadd",
            "emissary" to "Emissaries while one waits",
            "thicker" to "Bar height",
            "streaming" to "Names of others too",
            "too much chat" to "Things that belong together",
            "gamma" to "Brightness boost",
        )
    }
}
