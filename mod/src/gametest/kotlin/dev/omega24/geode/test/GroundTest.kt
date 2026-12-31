package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.game.WorldRenderTweaks
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext

/** "Dark behind menus" is behind each screen of our own too. The HUD editor shows the world as it is. */
class GroundTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            FakeSkyBlock(context, world).sidebar(" §7⏣ §bDwarven Village", PURSE, BITS)
            context.command("dim off")
            val own = WorldRenderTweaks.menuDim
            var darkened = 0
            context.on {
                WorldRenderTweaks.menuDim = {
                    darkened++
                    0.5f
                }
            }
            for ((name, open) in screens(context)) {
                context.on { darkened = 0 }
                open()
                context.settle()
                check(context.on { it.gui.screen() } != null) { "$name did not open" }
                val isDark = context.on { darkened > 0 }
                check(isDark == (name != "editor")) {
                    "$name: the world behind it is ${if (isDark) "" else "not "}dark"
                }
                context.setScreen { null }
            }
            context.on { WorldRenderTweaks.menuDim = own }
        }
    }

    private fun screens(context: ClientGameTestContext) = mapOf<String, () -> Unit>(
        "settings" to { context.on { Commands.open() } },
        "keys" to {
            val keys = Modules.all().first { it.module.id == "keys" }.module
            context.setScreen { checkNotNull(keys.screen)(null) }
        },
        "warps" to { context.command("warp") },
        "wiki" to { context.command("wiki-page Hyperion") },
        "sacks" to { context.command("pull") },
        "storage" to { context.command("find") },
        "editor" to { context.command("edit") },
    )
}
