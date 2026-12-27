package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Mobs
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.world.item.Items

/** Mobs with a line around them, but not behind a wall; own item looks; block outline and etherwarp; dark mode. */
class WorldLookTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }

        fun run(line: String) = context.runOnClient<RuntimeException> {
            val answer = Commands.run(line)
            check(!answer.startsWith("§c")) { "$line: $answer" }
        }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bThe End", "Purse: §61,204,551")
            fake.tab("§b§lInfo", "Area: §bThe End")
            val name = "§5Aspect of the Void"
            val sword = FakeSkyBlock.item(Items.DIAMOND_SWORD, "ASPECT_OF_THE_VOID", name, "§5§lEPIC") {
                putString("uuid", "one")
                putInt("ethermerge", 1)
            }
            fake.give(0, sword)
            world.server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 5")
            // What Hypixel sends: the mob, and a stand with its text right after it.
            val mobs = listOf(-2 to "§8[§7Lv55§8] §cZealot §a13k§f/§a13k§c❤", 1 to "§6✯ §cCrypt Lurker §a5M§c❤")
            for ((x, name) in mobs) {
                world.server
                    .runCommand("execute at @p run summon ${if (x < 0) "enderman" else "husk"} ~$x ~ ~6 {NoAI:1b}")
                world.server.runCommand(
                    "execute at @p run summon armor_stand ~$x ~2 ~6 {Marker:1b,Invisible:1b,NoGravity:1b," +
                        "CustomNameVisible:1b,CustomName:\"$name\"}",
                )
            }
            world.server.runCommand("execute at @p run summon husk ~5 ~ ~8 {NoAI:1b}")
            world.server.runCommand(
                "execute at @p run summon armor_stand ~5 ~2 ~8 {Marker:1b,Invisible:1b,NoGravity:1b," +
                    "CustomNameVisible:1b,CustomName:\"§cZealot §a1§c❤\"}",
            )
            world.server.runCommand("execute at @p run fill ~4 ~ ~7 ~6 ~3 ~7 stone")
            listOf("highlights on", "highlights names zealot aqua", "names on", "names size 150").forEach(::run)
            context.waitTicks(20)
            context.takeScreenshot("look-highlights")
            context.runOnClient<RuntimeException> { game ->
                check(Mobs.all.map { it.name }.sorted() == listOf("Crypt Lurker", "Zealot", "Zealot")) {
                    Mobs.all.map { it.name }
                }
                val lit = Mobs.all.count { Look.glows(it.entity) != 0 }
                check(lit == 2) { "$lit mobs have a line; the one behind the wall must have none" }
                check(game.player!!.mainHandItem.count == 1)
            }

            for (body in listOf("soft", "flat")) {
                run("highlights body $body")
                context.waitTicks(3)
                context.takeScreenshot("look-body-$body")
            }
            run("highlights boss rainbow")
            run("highlights names zealot rainbow, lurker rainbow")
            context.film("rainbow-mobs", 9.0)
            run("highlights boss reset")
            run("highlights body reset")

            listOf("look name &d&lWarp &bStick", "look model stick", "look glint on", "outline on", "dim on")
                .forEach(::run)
            context.input.holdKey { it.keyShift }
            context.waitTicks(10)
            context.takeScreenshot("look-item-etherwarp")
            context.input.releaseKey { it.keyShift }
            context.waitTicks(5)
            listOf("highlights names reset", "highlights off", "dim off").forEach(::run)
            world.server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 60")
            context.waitTicks(5)
            context.takeScreenshot("look-outline")

            val chest = FakeSkyBlock.item(Items.LEATHER_CHESTPLATE, "FANCY", "§6Fancy Chestplate", "§6§lLEGENDARY") {
                putString("uuid", "two")
            }
            fake.give(0, chest)
            context.waitTicks(3)
            listOf("look dye #8833FF", "look trim sentry gold", "names self 80").forEach(::run)
            fake.give(38, chest)
            fake.give(0, sword)
            world.server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 180 5")
            context.runOnClient<RuntimeException> {
                it.options.cameraType = net.minecraft.client.CameraType.THIRD_PERSON_FRONT
            }
            context.waitTicks(5)
            context.takeScreenshot("look-armor")
            context.runOnClient<RuntimeException> {
                it.options.cameraType = net.minecraft.client.CameraType.FIRST_PERSON
            }
            listOf("look clear", "outline off", "names size reset", "names self reset", "names off").forEach(::run)
            fake.give(0, chest)
            context.waitTicks(3)
            run("look clear")
        }
    }
}
