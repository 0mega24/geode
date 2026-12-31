package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import java.awt.Color
import javax.imageio.ImageIO
import kotlin.math.abs

/** "Dark behind menus" is behind each screen of our own too. The HUD editor shows the world as it is. */
class GroundTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        val (width, height, scale) = SIZES.getValue("6")
        context.input.resizeWindow(width, height)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(scale) }
        context.worldBuilder().create().use { world ->
            world.server.runCommand("time set noon")
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bDwarven Village", PURSE, BITS)
            context.waitTicks(40)

            fun run(line: String) = context.runOnClient<RuntimeException> {
                val answer = Commands.run(line)
                check(!answer.startsWith("§c")) { "$line: $answer" }
            }
            run("dim on")
            run("dim world 0")
            val open = mapOf<String, () -> Unit>(
                "settings" to { context.runOnClient<RuntimeException> { Commands.open() } },
                "keys" to {
                    context.setScreen {
                        checkNotNull(
                            Modules
                                .all()
                                .first { it.module.id == "keys" }
                                .module.screen,
                        )(null)
                    }
                },
                "warps" to { run("warp") },
                "wiki" to { run("wiki-page Hyperion") },
                "sacks" to { run("pull") },
                "storage" to { run("find") },
                "editor" to { run("edit") },
            )
            val wrong = ArrayList<String>()
            for (dark in listOf(0, 75, 95)) {
                run("dim menus $dark")
                for ((name, show) in open) {
                    // The sky does not stay as light as it was.
                    val world = light(context, "ground-world")
                    show()
                    context.waitTicks(5)
                    val seen = light(context, "ground-$name-$dark")
                    val wanted = if (name == "editor") world else world * (100 - dark) / 100
                    println("MEASURE $name at $dark %: light $seen, wanted $wanted")
                    if (abs(seen - wanted) > 12) wrong += "$name at $dark %: $seen, not $wanted"
                    context.setScreen { null }
                    context.waitTicks(2)
                }
            }
            check(wrong.isEmpty()) { wrong }
        }
    }

    /** How light the sky is at the right edge, where no screen of ours has anything. */
    private fun light(context: ClientGameTestContext, name: String): Int {
        val picture = ImageIO.read(context.takeScreenshot(name).toFile())
        return (20..40)
            .map { Color(picture.getRGB(picture.width - 3, picture.height * it / 100)) }
            .map { (it.red + it.green + it.blue) / 3 }
            .sorted()[10]
    }
}
