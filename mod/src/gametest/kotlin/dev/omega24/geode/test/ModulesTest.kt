package dev.omega24.geode.test

import com.google.gson.JsonParser
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Location
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.network.chat.ClickEvent
import net.minecraft.world.item.Items
import java.lang.ref.WeakReference
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.deleteIfExists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** Modules come and go in a running game, and the recorder saves what it should and nothing else. */
class ModulesTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar("§712/26/26 §8m123AB", " ", " §7⏣ §bJungle Temple", PURSE)
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows", " Server: §8m123AB")
            check(Boards.place == Location("Crystal Hollows", "Jungle Temple")) { "read ${Boards.place}" }

            AROUND.forEach { world.server.runCommand("execute at @p run $it") }
            context.runOnClient<RuntimeException> { Commands.run("recorder on") }
            context.waitTick()
            check(Modules.isRunning("recorder"))
            fake.actionBar("§c1,204/1,204❤     §a512§a❈ Defense     §b980/1,100✎ Mana")
            fake.chat("§6§lRARE DROP! §9Goblin Omelette §b(+212% ✯ Magic Find)")
            fake.chat("§8[§b201§8] §b[MVP§c+§b] Stranger§f: meet me at my island")
            fake
                .menu(
                    "Heart of the Mountain",
                    mapOf(
                        13 to
                            FakeSkyBlock.item(Items.PRISMARINE_SHARD, "DIVAN_DRILL", "§6Divan's Drill") {
                                putString("modifier", "auspicious")
                            },
                    ),
                )
            context.waitTicks(ROUND)
            context.takeScreenshot("recorder-menu")
            context.setScreen { null }
            fake.sidebar("§712/26/26 §8m123AB", " ", " §7⏣ §bMithril Deposits")
            context.takeScreenshot("recorder")
            context.runOnClient<RuntimeException> { Commands.run("recorder off") }
            check(!Modules.isRunning("recorder"))
            recording()

            values(context, fake)
            off(context)
            swap(context)
            context.runOnClient<RuntimeException> { Commands.run("recorder on") }
        }
        // It comes after the listener of Geode, when the game closes in the normal way.
        ClientLifecycleEvents.CLIENT_STOPPING.register {
            check(newest().readLines().last().contains("\"kind\":\"counts\"")) { "${newest()} has no end" }
            println("RECORDER ${newest()} has its end")
        }
    }

    private fun newest() =
        dataDir.resolve("recordings").listDirectoryEntries("*.jsonl").maxBy { Files.getLastModifiedTime(it) }

    private fun recording() {
        val file = newest()
        val lines = file.readLines().map { JsonParser.parseString(it).asJsonObject }
        val kinds = lines.map { it.get("kind").asString }.toSet()
        listOf("place", "actionbar", "chat", "menu", "inventory", "sidebar", "mob", "thing", "gem", "counts").forEach {
            check(it in kinds) { "no $it in $file" }
        }
        val text = file.readText()
        check("RARE DROP" in text && "DIVAN_DRILL" in text && "auspicious" in text)
        listOf("Stranger", "my island", "m123AB").forEach { check(it !in text) { "$it is in the recording" } }
    }

    /** Each word that only some feature knows says which one is off, with a button that turns it on. */
    private fun off(context: ClientGameTestContext) {
        val before = context.on { Modules.all().associate { it.module.id to it.isOn } }

        fun all(isOn: Boolean) = context.on { before.keys.forEach { id -> Modules.set(id, isOn) } }
        all(true)
        val words = context.on { Commands.complete("") }
        all(false)
        val gone = context.on { words - Commands.complete("").toSet() }
        check("soul" in gone && "go" in gone) { "these go with their feature: $gone" }
        val lost = context.on { gone.filterNot { "is off. [Turn on]" in Chats.answer(it).text.string } }
        check(lost.isEmpty()) { "these do not say what is off: $lost" }
        val answer = context.on { Chats.answer("soul all").text }
        context.on { Chats.tell(answer) }
        context.settle()
        context.takeScreenshot("command-off")
        val click = answer.siblings.firstNotNullOf { it.style.clickEvent as? ClickEvent.RunCommand }
        context.on { it.connection!!.sendCommand(click.command().removePrefix("/")) }
        waitFor(context, { "the button ${click.command()} did nothing" }) { Modules.isRunning("souls") }
        context.on { before.forEach { (id, isOn) -> Modules.set(id, isOn) } }
    }

    /** A new text in the values folder counts at once, and without the file it is as before. */
    private fun values(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun waitFor(area: String) {
            repeat(50) { i ->
                fake.sidebar("§712/26/26 §8m123AB", " ", " Place: §bMithril Deposits", "Purse: §6$i")
                if (Boards.place.area == area) return
                Thread.sleep(100)
            }
            error("the area is ${Boards.place.area} and not $area")
        }
        waitFor("")
        val file = dataDir.resolve("values/sidebar.json")
        file.writeText("""{"area": "^\\s*Place: (.+)"}""")
        waitFor("Mithril Deposits")
        file.deleteIfExists()
        waitFor("")
    }

    /** Only a dev build has loose jars to swap. A jar in the modules folder replaces the running module, and taking it away brings the old one back. */
    private fun swap(context: ClientGameTestContext) {
        val source = Path.of(System.getProperty("geode.modules") ?: return).resolve("recorder.jar")
        val target = dataDir.resolve("modules/recorder.jar")
        context.runOnClient<RuntimeException> { Commands.run("recorder on") }
        val old = running()
        source.copyTo(target, overwrite = true)
        FileSystems.newFileSystem(URI.create("jar:${target.toUri()}"), emptyMap<String, Any>()).use {
            Files.writeString(it.getPath("/changed"), "yes")
        }
        waitForFiles(context) { old.get() !in Modules.scopes() }
        check(Modules.isRunning("recorder")) { "the new module did not start" }
        target.deleteIfExists()
        context.runOnClient<RuntimeException> { Commands.run("recorder off") }
        waitForFiles(context) {
            System.gc()
            old.get() == null
        }
    }

    // In a function of its own: a leftover local variable would keep the module alive.
    private fun running() = WeakReference(Modules.scopes().single { it.name == "recorder" })

    /** Test ticks run faster than the clock, and the file watcher goes by the clock. */
    private fun waitForFiles(context: ClientGameTestContext, done: () -> Boolean) {
        repeat(50) {
            context.waitTick()
            if (context.computeOnClient<Boolean, RuntimeException> { done() }) return
            Thread.sleep(100)
        }
        error("nothing changed in 5 seconds")
    }

    private companion object {
        /** So many ticks until the recorder looked at all that is around you. */
        const val ROUND = 25
        val AROUND = listOf(
            "fill ~-6 ~ ~5 ~6 ~5 ~5 minecraft:red_stained_glass",
            "summon minecraft:cow ~2 ~ ~3 {NoAI:1b}",
            "summon minecraft:item ~-2 ~ ~3 {Item:{id:\"minecraft:diamond\",count:1}}",
        )
    }
}
