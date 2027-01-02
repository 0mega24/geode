package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.game.GameEvents
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.hypixel.data.type.GameType
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.exists

/** Nothing goes to the server before your yes, a no turns the module off, and the page deletes only at the second press. */
class ShareScreenTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private val calls = AtomicInteger()

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { server ->
            Thread.ofVirtual().start { count(server) }
            context.worldBuilder().create().use { world ->
                context.window(1920, 1056, 3)
                val fake = FakeSkyBlock(context, world)
                fake.sidebar(" §7⏣ §bJungle Temple", PURSE)
                fake.tab("§b§lInfo", "Area: §bCrystal Hollows")
                asks("127.0.0.1:${server.localPort}")
                page(dataDir.resolve("together/127.0.0.1_${server.localPort}.json").toString())
            }
        }
    }

    /** It only says who stands before it: that somebody calls is all there is to know. */
    private fun count(server: ServerSocket) {
        while (!server.isClosed) {
            val line = runCatching { server.accept() }.getOrNull() ?: return
            calls.incrementAndGet()
            line.use {
                val said = """{"word":"${"w".repeat(43)}","behind":"Cloudflare"}"""
                it.getInputStream().read(ByteArray(LONGEST))
                it
                    .getOutputStream()
                    .write("HTTP/1.1 200 OK\r\nContent-Length: ${said.length}\r\n\r\n$said".toByteArray())
            }
        }
    }

    private fun asks(server: String) {
        context.on { GameEvents.hypixel.send(ClientboundLocationPacket("mini1A", GameType.SKYBLOCK, null, null, null)) }
        context.command("together on")
        context.command("together address http://$server")
        sees(QUESTION, server)
        context.takeScreenshot("share-question")
        context.input.pressKey(InputConstants.KEY_ESCAPE)
        waitFor(context, { "closed is no no" }) { !Modules.isRunning("together") }

        context.command("together on")
        sees(QUESTION, server)
        click("No, turn it off")
        waitFor(context, { "no is no no" }) { !Modules.isRunning("together") }
        check(calls.get() == 0) { "${calls.get()} calls before a yes" }

        context.command("together on")
        sees(QUESTION, server)
        click("Yes, share")
        waitFor(context, { "nobody calls after the yes" }) { calls.get() > 0 }
        repeat(LONGEST_TICKS) { if (BEHIND !in Fits.all(context)) context.waitTick() }
        sees(BEHIND)
        context.takeScreenshot("share-question-behind")
        val before = calls.get()
        click("Yes, share")
        waitFor(context, { "nobody calls after the second yes" }) { calls.get() > before }
    }

    private fun page(file: String) {
        val kept = dataDir.fileSystem.getPath(file)
        check(kept.exists()) { "the yes is not kept" }
        context.command("party-share")
        sees("The server does not answer")
        sees("What the server has of you")
        click("Delete all")
        sees("Really delete all")
        check(Modules.isRunning("together")) { "one press was enough" }
        context.takeScreenshot("share-page")
        click("Really delete all")
        sees("Not signed in")
        check(kept.exists()) { "it says that it is deleted while the server was not asked" }
        click("Stop sharing")
        waitFor(context, { "it goes on" }) { !Modules.isRunning("together") }
        context.command("together on")
        context.command("together address reset")
        context.command("together off")
    }

    private fun sees(vararg words: String) {
        context.settle()
        val all = Fits.all(context)
        for (one in words) check(one in all) { "'$one' is not in: $all" }
    }

    private fun click(words: String) {
        val (x, y) = Fits.find(context, words)
        context.input.setCursorPos(x, y)
        context.settle()
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
    }

    private companion object {
        const val QUESTION = "What goes to this server"
        const val BEHIND = "Cloudflare stands before this server"
        const val LONGEST = 8192
        const val LONGEST_TICKS = 200
    }
}
