package dev.omega24.geode.test

import dev.omega24.geode.game.PathStyle
import dev.omega24.geode.game.Waypoints
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext

/** Pictures only, not for main. */
class PathPictures : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fun run(line: String) = world.server.runCommand(line)
            fake.sidebar(" §7⏣ §aYour Island", "Purse: §6123,456,789", "Bits: §b123,456")
            fake.tab("§b§lInfo", "Area: §aPrivate Island")
            context.window(1600, 900, 3)
            run("time set noon")
            val floors = listOf("moss_block", "stone", "packed_mud", "sandstone", "snow_block")
            floors.forEachIndexed { i, block -> run("fill -24 ${-61 + i} ${i * 8 - (if (i == 0) 12 else 0)} 40 ${-61 + i} 52 $block") }
            run("summon armor_stand 32 -34 19 {NoGravity:1b,Invisible:1b,Marker:1b,Rotation:[90f,62f],Tags:[\"eye\"]}")
            run("gamemode spectator @p")
            run("tp @p 0.5 -60 0.5 -15 12")
            context.settle()
            world.connection.waitForChunksDownload()
            context.command("go 17 -56 42")
            waitFor(context, { "no way" }) { Waypoints.walk != null }
            context.whole()
            context.waitTicks(20)
            context.takeScreenshot("way-eyes")
            context.on { game -> game.setCameraEntity(game.level!!.entitiesForRendering().first { it.entityTags().contains("eye") || it.type.toString().contains("armor_stand") }) }
            context.waitTicks(5)
            context.whole()
            context.takeScreenshot("way-above")
            context.on { game -> game.setCameraEntity(game.player!!) }
            for (look in PathStyle.entries.indices) {
                context.command("paths style ${PathStyle.entries[look].word}")
                run("tp @p 0.5 -60 0.5 -15 12")
                context.command("go stop")
                context.waitTicks(10)
                context.command("go 17 -56 42")
                waitFor(context, { "no way" }) { Waypoints.walk != null }
                for ((name, view) in mapOf("ahead" to "-15 12", "down" to "-15 38", "side" to "-50 20")) {
                    run("tp @p 0.5 -60 0.5 $view")
                    context.waitTicks(10)
                    context.takeScreenshot("look-$look-$name")
                }
                run("tp @p 3.3 -60 6.4 -15 20")
                context.waitTicks(10)
                context.takeScreenshot("look-$look-step")
            }
        }
    }
}
