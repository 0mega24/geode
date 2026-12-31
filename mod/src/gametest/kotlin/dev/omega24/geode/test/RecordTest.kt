package dev.omega24.geode.test

import dev.omega24.geode.hud.Hud
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.screens.TitleScreen
import java.io.DataInputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipFile

/** The login answer, or a question of the server before it. */
private val LOGIN = setOf(2, 4)

/** ReplayMod with the settings of the pack: each visit to a server leaves a whole file and asks nothing. */
class RecordTest : FabricClientGameTest {
    private val folder = FabricLoader.getInstance().gameDir.resolve("replay_recordings")
    private val raw = folder.resolve("raw").toFile()

    override fun runTest(context: ClientGameTestContext) {
        if (System.getProperty("geode.only") != "RecordTest") return
        context.setScreen { TitleScreen() }
        context.worldBuilder().createServer().use { server ->
            // Our HUD needs a place of SkyBlock.
            listOf(
                "objectives add side dummy \"SKYBLOCK\"",
                "players set line side 1",
                "players display name line side \"⏣ Crystal Hollows\"",
                "objectives setdisplay sidebar side",
            ).forEach { server.runCommand("scoreboard $it") }
            repeat(2) {
                val before = files()
                server.connect().use { visit ->
                    visit.waitForChunksDownload()
                    server.runCommand("summon minecraft:creeper")
                    waitFor(context, { "no sign while it records" }) { Hud.drawn.keys.any { it.name == "replay" } }
                    context.takeScreenshot("recording")
                    context.waitTicks(200)
                }
                waitFor(context) { (files() - before).isNotEmpty() }
                context.waitTicks(20)
                val screen = context.computeOnClient<String, RuntimeException> { "${it.gui.screen()?.javaClass?.name}" }
                check("replaymod" !in screen) { "leaving the server opened $screen" }
                (files() - before).forEach(::checkWhole)
                check(raw.list().isNullOrEmpty()) { "the whole recording was moved to raw" }
            }
        }
        context.setScreen { TitleScreen() }
    }

    private fun files() = folder
        .toFile()
        .listFiles { file -> file.extension == "mcpr" }
        .orEmpty()
        .toSet()

    /** Every packet is time, length and content; the last one ends where the file ends. */
    private fun checkWhole(file: File) = ZipFile(file).use { zip ->
        val sum = String(zip.getInputStream(zip.getEntry("recording.tmcpr.crc32")).readBytes()).trim()
        val content = zip.getInputStream(zip.getEntry("recording.tmcpr"))
        val crc = CRC32()
        var packets = 0
        var last = 0
        DataInputStream(CheckedInputStream(content, crc).buffered()).use { input ->
            while (true) {
                val first = input.read()
                if (first < 0) break
                last = (first shl 24) or (input.readUnsignedByte() shl 16) or input.readUnsignedShort()
                val packet = ByteArray(input.readInt())
                input.readFully(packet)
                if (packets == 0) check(packet[0].toInt() in LOGIN) { "$file starts after the login" }
                packets++
            }
        }
        check(crc.value.toString() == sum) { "$file: the checksum is wrong" }
        check(packets > 100 && last > 1000) { "$file: only $packets packets in $last ms" }
        println("RECORDED $file: $packets packets, $last ms")
    }
}
