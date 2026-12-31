package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.CameraType
import java.awt.Color
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.math.abs

/** With "Name tag size" the whole tag grows, the gaps too, and its lowest line stays where it is. */
class NameTagTest : FabricClientGameTest {
    /** The rows of one colour in a picture. */
    private class Line(val top: Int, val bottom: Int) {
        val height get() = bottom - top + 1
    }

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bThe End", PURSE)

            fun server(line: String) = world.server.runCommand(line)

            fun run(line: String) = context.runOnClient<RuntimeException> {
                val answer = Commands.run(line)
                check(!answer.startsWith("§c")) { "$line: $answer" }
            }
            server("time set noon")
            server("execute as @p at @s run tp @s ~ ~ ~ 0 -5")
            // The name, and under it the health as Hypixel shows it.
            server("team add red")
            server("team modify red color red")
            server("team join red @p")
            server("scoreboard objectives add hearts dummy \"§dHHHHH\"")
            server("scoreboard objectives setdisplay below_name hearts")
            server("scoreboard players set @p hearts 2551")
            // Each line over a mob or an NPC is a stand of its own.
            server("execute at @p run summon husk ~ ~ ~5 {NoAI:1b,Rotation:[180f,0f]}")
            for ((high, text) in listOf(2.75 to "§cHHHHHHHH", 2.5 to "§fHHHHHHHHHHH", 2.25 to "§dHHHHH")) {
                server(
                    "execute at @p run summon armor_stand ~ ~$high ~5 {Marker:1b,Invisible:1b,NoGravity:1b," +
                        "CustomNameVisible:1b,CustomName:\"$text\"}",
                )
            }
            listOf("names on", "names own on", "highlights off").forEach(::run)
            for ((name, camera) in listOf("mob" to CameraType.FIRST_PERSON, "own" to CameraType.THIRD_PERSON_FRONT)) {
                context.runOnClient<RuntimeException> { it.options.cameraType = camera }
                val sizes = listOf(100, 50, 200).associateWith { size ->
                    run("names size $size")
                    context.waitTicks(10)
                    val picture = ImageIO.read(context.takeScreenshot("tag-$name-$size").toFile())
                    line(picture, isBlue = false) to line(picture, isBlue = true)
                }
                val (top, low) = sizes.getValue(100)
                val gap = (low.bottom - top.bottom).toFloat() / low.height
                val wrong = sizes.mapNotNull { (size, lines) ->
                    val now = (lines.second.bottom - lines.first.bottom).toFloat() / lines.second.height
                    println("MEASURE $name at $size %: gap $now of a line, lowest row ${lines.second.bottom}")
                    "$name at $size %: the gap is $now lines, not $gap; the lowest row ${lines.second.bottom}, not ${low.bottom}"
                        .takeIf { abs(now - gap) > 0.15f || abs(lines.second.bottom - low.bottom) > low.height / 3 }
                }
                check(wrong.isEmpty()) { wrong }
            }
        }
    }

    /** Red for the upper line and pink for the lowest one; nothing else in the world has these. */
    private fun line(picture: BufferedImage, isBlue: Boolean): Line {
        val rows = (0 until picture.height * 3 / 4).filter { y ->
            (picture.width / 4 until picture.width * 3 / 4).count { x ->
                val color = Color(picture.getRGB(x, y))
                color.red > 200 && color.green < 130 && (if (isBlue) color.blue > 200 else color.blue < 130)
            } > 5
        }
        check(rows.isNotEmpty()) { "no ${if (isBlue) "pink" else "red"} text in the picture" }
        return Line(rows.first(), rows.last())
    }
}
