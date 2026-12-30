package dev.omega24.geode.test

import dev.omega24.geode.engine.Boot
import me.shedaniel.rei.api.common.plugins.PluginManager
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.fabricmc.loader.api.FabricLoader
import java.net.URLClassLoader
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteIfExists
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * A hidden game for many agents, one after the other; `scripts/game` starts it and writes the tasks. It names only the
 * engine: the kit and all other tests come from the space of the agent and are swapped together.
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
            context.worldBuilder().create().use(::inWorld)
        }
    }

    private fun inWorld(world: TestSingleplayerContext) {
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

    private fun atTitle(task: String): String {
        clean()
        if (task.word == "clean") return "ok"
        val name = task.substringAfter(' ')
        val from = System.nanoTime()
        System.setProperty("geode.only", name)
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
        val kit = folder.resolve("kit.jar").readBytes()
        context.runOnClient<RuntimeException> {
            check(Boot.swap(kit)) { "the new code does not run; the old one goes on" }
        }
        tests = TestCode(folder.resolve("test.jar"), Boot.ports.javaClass.classLoader)
        return "swapped in %.0f ms".format(Boot.lastMs)
    }

    /** As in a game that just started: no settings, no data, the plain window. */
    @OptIn(ExperimentalPathApi::class)
    private fun clean() {
        waitForRei()
        val loader = FabricLoader.getInstance()
        val own = listOf(loader.gameDir, loader.configDir).map { it.resolve("geode") }
        context.runOnClient<RuntimeException> { game ->
            check(Boot.fresh { own.forEach { it.deleteRecursively() } }) { "the code does not start without settings" }
            game.gui.toastManager().clear()
        }
        plainWindow()
        tests = TestCode(folder.resolve("test.jar"), Boot.ports.javaClass.classLoader)
    }

    private fun plainWindow() {
        context.restoreDefaultGameOptions()
        context.input.resizeWindow(WIDTH, HEIGHT)
        context.input.setCursorPos(0.0, 0.0)
    }

    /** The tests of one space on top of its kit. Classes of the kit come from there, never from the start of the game. */
    private class TestCode(jar: Path, kit: ClassLoader) : URLClassLoader(arrayOf(jar.toUri().toURL()), kit) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> = synchronized(getClassLoadingLock(name)) {
            if (!name.startsWith("$TESTS.")) return super.loadClass(name, resolve)
            findLoadedClass(name) ?: findClass(name)
        }

        override fun getResource(name: String) = findResource(name) ?: super.getResource(name)

        fun test(name: String) =
            loadClass("$TESTS.$name").getDeclaredConstructor().newInstance() as FabricClientGameTest

        @Suppress("UNCHECKED_CAST")
        fun hands(context: ClientGameTestContext, world: TestSingleplayerContext) =
            loadClass("$TESTS.Hands")
                .getConstructor(ClientGameTestContext::class.java, TestSingleplayerContext::class.java)
                .newInstance(context, world) as (String) -> Any
    }

    private companion object {
        const val TESTS = "dev.omega24.geode.test"
        const val IDLE_MS = 50L
        const val WIDTH = 1920
        const val HEIGHT = 1056
        val AT_TITLE = listOf("clean", "test")
        val String.word get() = substringBefore(' ')
    }
}
