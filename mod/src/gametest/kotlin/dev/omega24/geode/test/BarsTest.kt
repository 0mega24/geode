package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.hud.Hud
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext

/** Health, defense and mana as one part, and as parts that you place one by one. */
class BarsTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            context.window(1920, 1056, 3)
            // The same light in every run, so that two pictures can be compared.
            listOf("gamerule advance_time false", "time set noon").forEach(world.server::runCommand)
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE, BITS)
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows")

            fun say() = fake.actionBar("§61,900/1,700\uE010     §a336\uE008     §b312/848\uE003")

            fun run(line: String) = context.on { Commands.run(line) }.let {
                check(!it.startsWith("§c")) { "$line: $it" }
            }

            fun shows(name: String, vararg parts: String) {
                say()
                context.settle()
                val shown = context.on {
                    Hud.drawn
                        .filterValues { it.width() > 0 }
                        .keys
                        .map { it.name }
                }
                check(shown.filter { it in ALL }.toSet() == parts.toSet()) { "$name: $shown" }
                Fits.check(context)
                context.takeScreenshot("bars-$name")
            }

            fun both(name: String, vararg parts: String) {
                listOf("strip off", "grid off").forEach(::run)
                shows("$name-hotbar", *parts)
                listOf("strip on", "grid on").forEach(::run)
                shows("$name-strip", *parts)
            }
            both("together", "bars")
            run("bars together bar and number")
            both("apart", "health", "defense", "mana")
            run("bars together nothing")
            both("single", *(ALL - "bars").toTypedArray())
            run("bars number off")
            shows("no-numbers", "health", "defense", "mana")
            run("bars number above")
            // Where somebody could want them: around the middle of the screen.
            run("bars healthPlace middle middle -0.1 0.1")
            run("bars healthNumberPlace middle middle -0.1 0.06")
            run("bars manaPlace middle middle 0.1 0.1")
            run("bars manaNumberPlace middle middle 0.1 0.06")
            run("bars defensePlace middle middle 0 0.1")
            shows("placed", *(ALL - "bars").toTypedArray())
            run("bars together all")
            shows("again", "bars")
        }
    }

    private companion object {
        val ALL = listOf("bars", "health", "defense", "mana", "healthNumber", "manaNumber")
    }
}
