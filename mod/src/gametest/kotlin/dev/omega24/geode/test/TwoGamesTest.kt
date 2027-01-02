package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Gained
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.together.Fact
import dev.omega24.geode.together.Finds
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.hypixel.data.type.GameType
import net.hypixel.modapi.packet.impl.clientbound.ClientboundPartyInfoPacket
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket
import java.nio.file.Path
import java.util.UUID
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * One of two games that share over a real server. `scripts/two-games` starts both, and says in a folder what each does
 * next: `3.do` has the words, and `3.done` what came of them.
 */
class TwoGamesTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        val folder = Path.of(System.getProperty("geode.two"))
        writeItemData()
        context.worldBuilder().create().use { world ->
            context.window(960, 720, 2)
            fake = FakeSkyBlock(context, world)
            listOf("recipes off", "recipes on").forEach(context::command)
            waitFor(context, { "no item data" }) { SkyItems.catalog != null }
            fake.sidebar(" §7⏣ §cThe Catacombs", PURSE)
            fake.tab("§b§lInfo", "Area: §cCatacombs")
            world.server.runCommand("execute as @a at @s run tp @s ~ ~ ~ 0 20")
            context.whole()
            generateSequence(1) { it + 1 }.map { folder.resolve("$it.do") }.takeWhile { next(it) }.forEach { _ -> }
        }
    }

    /** Films while it waits. The names are the time of the PC, so the pictures of both games fit together. */
    private fun next(file: Path): Boolean {
        while (!file.exists()) picture()
        val words = file.readText()
        val said = runCatching { act(words.substringBefore(' '), words.substringAfter(' ', "")) }
            .getOrElse { "FAILED $words: ${it.message}" }
        val done = file.resolveSibling("${file.fileName.toString().substringBefore('.')}.done")
        val part = done.resolveSibling("part")
        part.writeText(said)
        part.moveTo(done)
        return words != "end"
    }

    private fun picture() {
        if (System.getProperty("geode.film") != null) context.takeScreenshot("film-${System.currentTimeMillis()}")
        context.waitTick()
    }

    private fun act(what: String, rest: String): String {
        when (what) {
            "party" -> party(rest.split(' '))
            "geode" -> context.command(rest)
            "secret" -> context.on { Finds.seen.send(Fact("dungeon", "secret", rest, 1)) }
            "goal" -> context.on { Goals.add(checkNotNull(Goals.read(rest))) }
            "gain" -> context.on { Session.gained.send(gained(rest)) }
            "press" -> context.input.pressKey(InputConstants.getKey(rest))
            "click" -> click(rest)
            "close" -> context.setScreen { null }
            "sees" -> sees({ rest in it }) { Fits.all(context) }
            "misses" -> sees({ rest !in it }) { Fits.all(context) }
            "marks" -> sees({ rest in it }) { context.on { Waypoints.names.joinToString() } }
            "end" -> Unit
            else -> error("no such word")
        }
        context.settle()
        return "done"
    }

    private fun gained(text: String) = Gained("item", text.substringAfter(' '), text.substringBefore(' ').toDouble())

    /** The server, and then who is in the party, as Hypixel tells mods. */
    private fun party(words: List<String>) = context.on {
        GameEvents.hypixel.send(ClientboundLocationPacket(words[0], GameType.SKYBLOCK, null, null, null))
        val members = words.drop(1).map(UUID::fromString).associateWith {
            ClientboundPartyInfoPacket.PartyMember(it, ClientboundPartyInfoPacket.PartyRole.MEMBER)
        }
        GameEvents.hypixel.send(ClientboundPartyInfoPacket(2, true, members))
    }

    private fun sees(isThere: (String) -> Boolean, look: () -> String) {
        val end = System.nanoTime() + LONGEST_S * 1_000_000_000
        var all = look()
        while (!isThere(all)) {
            check(System.nanoTime() < end) { "not so: $all" }
            picture()
            all = look()
        }
    }

    private fun click(words: String) {
        val (x, y) = Fits.find(context, words)
        context.input.setCursorPos(x, y)
        context.settle()
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
    }

    private companion object {
        const val LONGEST_S = 40L
    }
}
