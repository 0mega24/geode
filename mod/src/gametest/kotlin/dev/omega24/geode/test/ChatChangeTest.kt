package dev.omega24.geode.test

import dev.omega24.geode.core.plain
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.ChatMotion
import dev.omega24.geode.mixin.ChatAccessor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

/**
 * A line that gets another text changes alone: in each picture around it all other lines are the same to the pixel. The
 * ground of the chat lets nothing of the world through for that.
 */
class ChatChangeTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            context.command("timers off")
            context.command("chat adds on")
            context.window(1920, 1056, 3)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE, BITS)
            waitFor(context, { "not on SkyBlock" }) { context.on { ChatBox.isOurs } }
            val before = context.on { it.options.textBackgroundOpacity().get() }
            context.on { it.options.textBackgroundOpacity().set(1.0) }
            around("closed")
            context.input.pressKey { it.keyChat }
            around("open")
            context.setScreen { null }
            gone()
            souls()
            context.on { it.options.textBackgroundOpacity().set(before) }
            context.command("chat adds reset")
            context.command("timers on")
        }
    }

    private fun lines() = context.on { (0 until ROWS).map { "${ChatBox.line(it)}" } }

    private fun around(name: String) {
        context.on {
            it.gui.hud.chat
                .clearMessages(true)
        }
        fake.chat(pristine(3))
        fake.chat("§7One line between")
        fake.chat(BLOCKS)
        for (word in listOf("first", "second", "third")) fake.chat("§7The $word line after them")
        still(context)
        changes("$name-sum", "Pristine") { fake.chat(pristine(4)) }
        changes("$name-count", "There are blocks") { fake.chat(BLOCKS) }
        changes("$name-both", "There are blocks", "Pristine") {
            fake.chat(BLOCKS)
            fake.chat(pristine(5))
        }
    }

    /** Only the lines that begin with one of these [words] are others after the [change], and that from one picture to the next. */
    private fun changes(name: String, vararg words: String, change: () -> Unit) {
        val old = lines()
        val first = picture("$name-0")
        fake.wait = 0
        change()
        fake.wait = 3
        for (i in 1..FRAMES) {
            val now = picture("$name-$i")
            for ((row, line) in old.withIndex()) {
                if (words.any(line::startsWith)) continue
                check(now[row] contentEquals first[row]) { "$name: '$line' is another one in picture $i" }
            }
            context.waitTick()
        }
        val now = lines()
        for ((before, after) in old.zip(now)) {
            val isOther = words.any(before::startsWith)
            check(before != after == isOther && words.any(after::startsWith) == isOther) { "$name: $old\n$now" }
        }
    }

    /** The pixels of each line, the lowest first, without the top of it: a `y` above it has its shadow there. */
    private fun picture(name: String): List<IntArray> {
        val picture: BufferedImage = ImageIO.read(context.takeScreenshot("chat-change-$name").toFile())
        val (scale, low, wide) = context.on {
            Triple(it.window.guiScale, it.window.guiScaledHeight - ChatBox.bottom(), ChatBox.right)
        }
        return List(ROWS) { row ->
            picture
                .getRGB(
                    0,
                    (low - (row + 1) * LINE + 1) * scale,
                    wide * scale,
                    (LINE - 1) * scale,
                    null,
                    0,
                    wide * scale,
                )
        }
    }

    /** A line that has faded comes again below all others, or nobody would see that it counts up. */
    private fun gone() {
        waitFor(context, { "it does not fade" }) {
            context.on { game -> rows(game).all { game.gui.hud.guiTicks - it.parent().addedTime > FADED } }
        }
        fake.chat("§7Another one")
        fake.chat(BLOCKS)
        waitFor(context, { "${lines()}" }) { lines().first().startsWith("There are blocks") }
        check(lines().count { it.startsWith("There are blocks") } == 1) { "twice: ${lines()}" }
    }

    /** Both lines of a soul come with each one, and here the guide never told how many you have. */
    private fun souls() {
        context.on {
            it.gui.hud.chat
                .clearMessages(true)
        }
        val others = listOf(
            "§6Ragnarok §ais ready to use! Press §6§lDROP§a to activate it!",
            "§cWarning! The instance will close in 10s.",
            "§eYou left the party.",
        )
        for (line in List(SOULS) { listOf(SOUL, TIA) }.flatten() + others) fake.chat(line)
        still(context)
        context.takeScreenshot("chat-change-souls")
        val now = context.on { ChatBox.all.map { it.string } }
        check(now.count { "Fairy Soul" in it } == 1 && now.any { "x$SOULS" in it }) { "souls: $now" }
        check(now.count { it == TIA.plain } == 1) { "the line about Tia: $now" }
    }

    private fun pristine(count: Int) = "§d§lPRISTINE! §fYou found §a\uE010 Flawed Ruby Gemstone §8x$count§f!"

    private companion object {
        const val BLOCKS = "§cThere are blocks in the way!"
        const val SOUL = "§d§lSOUL! §fYou found a §dFairy Soul§f!"
        const val TIA = "§7Talk to §dTia the Fairy §7in §bWilderness §7to learn about how souls work!"
        const val SOULS = 3
        const val ROWS = 6
        const val LINE = 9
        const val FRAMES = 10

        /** Ticks after which the closed chat does not show a line any more. */
        const val FADED = 220
    }
}

/** Until no line of the chat slides any more. */
fun still(context: ClientGameTestContext) = waitFor(context, { "the chat moves" }) {
    context.on { game -> rows(game).all { ChatMotion.slide(it) == 0f } }
}

private fun rows(game: Minecraft) = (game.gui.hud.chat as ChatAccessor).`geode$lines`()
