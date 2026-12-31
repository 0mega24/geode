package dev.omega24.geode.test

import dev.omega24.geode.loader.HotReloader
import me.shedaniel.rei.api.common.plugins.PluginManager
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.network.chat.Component
import java.net.URLClassLoader
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.copyToRecursively
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * A hidden game for many agents, one after the other; `scripts/game` starts it and writes the tasks. It names only the
 * loader: the live code and all other tests come from the space of the agent and are swapped together.
 */
class Shared : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var folder: Path
    private lateinit var tests: TestCode
    private val tasks = ArrayDeque<String>()
    private val answers = ArrayList<String>()

    override fun runTest(context: ClientGameTestContext) {
        folder = Path.of(System.getProperty("geode.shared") ?: return)
        this.context = context
        load()
        plainWindow()
        while (true) {
            while (tasks.firstOrNull()?.word in AT_TITLE) answer(::atTitle)
            if (isConnected()) {
                inWorld(null)
                leave()
                if (tasks.first().word != "play") plainLooks()
            } else {
                context.worldBuilder().create().use(::inWorld)
            }
        }
    }

    /** After `play`: the game stands in the world of a recording. */
    private fun isConnected() = context.computeOnClient<Boolean, RuntimeException> { it.level != null }

    private fun leave() = context.runOnClient<RuntimeException> { game ->
        game.level?.disconnect(Component.empty())
        game.disconnect(TitleScreen(), false)
    }

    /** Without the pack that a recording may have brought. */
    private fun plainLooks() {
        val done = context.computeOnClient<CompletableFuture<*>?, RuntimeException> { game ->
            if (game.resourcePackRepository.removePack("file/looks.zip")) game.reloadResourcePacks() else null
        }
        while (done?.isDone == false) context.waitTick()
    }

    private fun inWorld(world: TestSingleplayerContext?) {
        var hands = tests.hands(context, world)
        while (true) {
            while (tasks.isEmpty()) next()
            when (tasks.first().word) {
                in AT_TITLE -> {
                    return
                }

                "load" -> {
                    answer { load() }
                    hands = tests.hands(context, world)
                }

                else -> {
                    answer(hands)
                }
            }
        }
    }

    /** Says what came of the tasks before, and waits for new ones. */
    private fun next() {
        val part = folder.resolve("done.part")
        part.writeText(answers.joinToString("\n") + "\n")
        part.moveTo(folder.resolve("done"), overwrite = true)
        answers.clear()
        val file = folder.resolve("do")
        while (!file.exists()) {
            context.waitTick()
            Thread.sleep(IDLE_MS)
        }
        tasks += file.readText().lines().filter(String::isNotBlank)
        file.deleteIfExists()
    }

    private fun answer(act: (String) -> Any) {
        val task = tasks.first()
        answers += "$task: ${runCatching { act(task) }.getOrElse { failed(task, it) }}"
        tasks.removeFirst()
    }

    private fun failed(task: String, error: Throwable): String {
        println("Shared: $task")
        error.printStackTrace()
        return "FAILED $error"
    }

    private fun atTitle(task: String): Any {
        if (task.word == "play") {
            if (isConnected()) leave()
            return tests.raw(context)(task)
        }
        clean(task.word)
        if (task.word == "clean") return "ok"
        val (name, rows) = task.substringAfter(' ').let { it.substringBefore(' ') to it.substringAfter(' ', "") }
        val from = System.nanoTime()
        System.setProperty("geode.rows", rows)
        System.setProperty("geode.only", name)
        System.setProperty("geode.setup", SETUPS[task.word] ?: "default")
        try {
            tests.test(name).runTest(context)
        } finally {
            System.setProperty("geode.only", javaClass.simpleName)
            clean()
        }
        return "passed in %.1f s".format((System.nanoTime() - from) / 1e9)
    }

    /** A second reload of REI inside the first one loses half of its items. */
    private fun waitForRei() {
        while (PluginManager.areAnyReloading()) context.waitTick()
    }

    private fun load(): String {
        waitForRei()
        val code = folder.resolve("geode-code.jar").readBytes()
        context.runOnClient<RuntimeException> {
            check(HotReloader.swap(code)) { "the new code does not run; the old one goes on" }
        }
        tests = TestCode(folder.resolve("test.jar"), HotReloader.mixinCalls.javaClass.classLoader)
        return "swapped in %.0f ms".format(HotReloader.lastMs)
    }

    /**
     * As in a game that just started: no data and the plain window. The [setup] `own` has a copy of the user's settings,
     * `strip` has our status bar and grid, and all others have no settings file.
     */
    @OptIn(ExperimentalPathApi::class)
    private fun clean(setup: String = "") {
        waitForRei()
        val loader = FabricLoader.getInstance()
        val own = listOf(loader.gameDir, loader.configDir).map { it.resolve("geode") }
        context.runOnClient<RuntimeException> { game ->
            val runs = HotReloader.fresh {
                own.forEach { it.deleteRecursively() }
                if (setup == "own") {
                    Path
                        .of(System.getProperty("geode.settings"))
                        .copyToRecursively(own.last(), followLinks = true)
                }
                if (setup == "strip") {
                    own
                        .last()
                        .createDirectories()
                        .resolve("settings.json")
                        .writeText(STRIP)
                }
            }
            check(runs) { "the code does not start with these settings" }
            game.gui.toastManager().clear()
        }
        plainWindow()
        tests = TestCode(folder.resolve("test.jar"), HotReloader.mixinCalls.javaClass.classLoader)
    }

    private fun plainWindow() {
        context.restoreDefaultGameOptions()
        context.input.resizeWindow(WIDTH, HEIGHT)
        context.input.setCursorPos(0.0, 0.0)
    }

    /** The tests of one space on top of its live code. Classes of that code come from there, never from the start of the game. */
    private class TestCode(jar: Path, live: ClassLoader) : URLClassLoader(arrayOf(jar.toUri().toURL()), live) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> = synchronized(getClassLoadingLock(name)) {
            // The live code never looks into the game for a class of ours, and a second clock would move nothing.
            if (name.startsWith("$TESTS.TestClock")) return Shared::class.java.classLoader.loadClass(name)
            if (!name.startsWith("$TESTS.")) return super.loadClass(name, resolve)
            findLoadedClass(name) ?: findClass(name)
        }

        override fun getResource(name: String) = findResource(name) ?: super.getResource(name)

        fun test(name: String) =
            loadClass("$TESTS.$name").getDeclaredConstructor().newInstance() as FabricClientGameTest

        @Suppress("UNCHECKED_CAST")
        fun raw(context: ClientGameTestContext) = loadClass("$TESTS.Raw")
            .getConstructor(ClientGameTestContext::class.java)
            .newInstance(context) as (String) -> Any

        @Suppress("UNCHECKED_CAST")
        fun hands(context: ClientGameTestContext, world: TestSingleplayerContext?) =
            loadClass("$TESTS.Hands")
                .getConstructor(ClientGameTestContext::class.java, TestSingleplayerContext::class.java)
                .newInstance(context, world) as (String) -> Any
    }

    private companion object {
        const val TESTS = "dev.omega24.geode.test"

        /** As the sheets and [Fits] call them. */
        val SETUPS = mapOf("own" to "mine", "strip" to "strip")
        const val STRIP = """{"strip": true, "grid": true, "defaults.0.2": true, "defaults.recorder": true}"""
        const val IDLE_MS = 50L
        const val WIDTH = 1920
        const val HEIGHT = 1056
        val AT_TITLE = listOf("clean", "test", "own", "strip", "play")
        val String.word get() = substringBefore(' ')
    }
}
