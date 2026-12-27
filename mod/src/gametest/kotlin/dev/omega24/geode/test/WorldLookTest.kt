package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Mobs
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.Items

/** Mobs with a line around them, but not behind a wall; own item looks; block outline and etherwarp; dark mode. */
class WorldLookTest : FabricClientGameTest {
    /** The arm keeps the time of the blocks while you dig, and is that of the game again after it. */
    private fun dig(context: ClientGameTestContext, command: (String) -> Unit) {
        fun swing() = context.computeOnClient<Float?, RuntimeException> { Look.swing(0.5f) }
        command("execute at @p run fill ~-1 ~1 ~2 ~1 ~2 ~3 dirt")
        context.waitTicks(5)
        check(swing() == null) { "the arm swings with nothing to do" }
        context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(8)
        val seen = List(4) { swing().also { context.waitTicks(1) } }
        context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
        check(seen.all { it != null } && seen.toSet().size == 4) { "the arm does not move with the blocks: $seen" }
        context.waitTicks(20)
        check(swing() == null) { "the arm did not come to rest" }
        command("gamemode survival @p")
        context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.film("swing", 6.0)
        context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
        command("gamemode creative @p")
        command("execute at @p run fill ~-1 ~1 ~2 ~1 ~2 ~3 air")
        context.waitTicks(5)
    }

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

            dig(context) { world.server.runCommand(it) }
            listOf("hand hit aqua", "hand hitStrength 80").forEach(::run)
            world.server.runCommand("execute at @p run damage @e[type=husk,limit=1,sort=nearest] 1")
            context.waitTicks(3)
            val hurt = context.computeOnClient<Int, RuntimeException> { game ->
                game.level!!.entitiesForRendering().count { it is LivingEntity && it.hurtTime > 0 }
            }
            check(hurt == 1) { "$hurt mobs are hurt" }
            context.takeScreenshot("look-hit")
            listOf("hand hit reset", "hand hitStrength reset").forEach(::run)
            context.waitTicks(20)

            run("light on")
            // A player in creative mode does not burn.
            world.server.runCommand("effect give @p resistance infinite 5 true")
            world.server.runCommand("gamemode survival @p")
            for (block in listOf("fire", "lava", "water")) {
                world.server.runCommand("execute at @p run fill ~ ~ ~ ~ ~1 ~ $block")
                // A player burns only after a second in the fire.
                context.waitTicks(if (block == "fire") 40 else 10)
                if (block == "fire") {
                    check(context.computeOnClient<Boolean, RuntimeException> { it.player!!.isOnFire }) { "no fire" }
                    run("light fire 100")
                    context.waitTicks(3)
                    context.takeScreenshot("look-in-fire-full")
                    run("light fire reset")
                    context.waitTicks(3)
                }
                context.takeScreenshot("look-in-$block")
                world.server.runCommand("execute at @p run fill ~ ~ ~ ~ ~1 ~ air")
            }
            world.server.runCommand("gamemode creative @p")
            world.server.runCommand("effect clear @p")
            run("light off")
            context.waitTicks(10)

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
