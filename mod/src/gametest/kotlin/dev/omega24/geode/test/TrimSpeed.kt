package dev.omega24.geode.test

import dev.omega24.geode.core.Perf
import dev.omega24.geode.game.Doll
import dev.omega24.geode.game.ItemLook
import dev.omega24.geode.game.ItemLooks
import dev.omega24.geode.game.TrimFolder
import dev.omega24.geode.game.TrimTextures
import dev.omega24.geode.hud.Theme
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.InactivityFpsLimit
import net.minecraft.client.gui.components.debug.DebugScreenEntries
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus
import net.minecraft.client.resources.model.EquipmentClientInfo.LayerType
import net.minecraft.world.entity.Entity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

/** What trims cost on both chips, for one player in full armor and for many: `-Ponly=TrimSpeed`. It fails for nothing. */
class TrimSpeed : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private val armor by lazy {
        listOf(Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS)
            .mapIndexed { i, item -> FakeSkyBlock.item(item, "PIECE", "Piece") { putString("uuid", "piece$i") } }
    }

    override fun runTest(context: ClientGameTestContext) {
        if (System.getProperty("geode.only") != "TrimSpeed") return
        this.context = context
        TestClock.real()
        context.worldBuilder().create().use { world ->
            FakeSkyBlock(context, world)
            files()
            context.window(2576, 1415, 4)
            context.on {
                it.options.framerateLimit().set(260)
                it.options.enableVsync().set(false)
                it.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED)
                it.debugEntries.setStatus(DebugScreenEntries.GPU_UTILIZATION, DebugScreenEntryStatus.ALWAYS_ON)
            }
            context.whole()
            for (count in listOf(1, 20)) players(count)
            making()
        }
    }

    private val sunset = Theme.gradients.getValue("Sunset")
    private val looks = linkedMapOf(
        "no trim" to null,
        "trim of the game" to ItemLook(trim = "silence gold"),
        "own colors, still" to ItemLook(trim = "silence gold", trimColors = sunset),
        "own colors, moving" to ItemLook(trim = "silence gold", trimColors = sunset, trimMoves = true),
        "own file, moving in both ways" to
            ItemLook(trim = "silence gold", trimFile = "Small", trimColors = sunset, trimMoves = true),
    )

    /** One that is as small as those of the game, and the largest that a file may be. */
    private fun files() {
        val folder = TrimFolder.OWN.path.createDirectories()
        for ((name, wide, frames) in listOf(Triple("Small", 64, 8), Triple("Wide", 512, 1), Triple("Tall", 512, 16))) {
            val high = wide / 2
            val picture = BufferedImage(wide, high * frames, BufferedImage.TYPE_INT_ARGB)
            for (y in 0 until high * frames) {
                for (x in 0 until wide) {
                    val gray = GRAYS[(x + y + y / high) % GRAYS.size]
                    picture.setRGB(x, y, java.awt.Color(gray, gray, gray).rgb)
                }
            }
            for (file in listOf(name, "${name}_legs")) {
                ImageIO.write(picture, "png", folder.resolve("$file.png").toFile())
                folder.resolve("$file.png.mcmeta").writeText("""{"animation": {"frametime": 2}}""")
            }
        }
        context.on { TrimFolder.OWN.changed() }
    }

    private fun players(count: Int) {
        val all = context.on { game ->
            val me = game.player!!
            me.setYRot(0f)
            me.setXRot(0f)
            List(count) { i ->
                Doll(game.level!!, me, armor).also {
                    it.snapTo(me.x + (i % ROW - if (count > 1) ROW / 2 else 0), me.y + i / ROW, me.z + 5, 180f, 0f)
                    it.isNoGravity = true
                    game.level!!.addEntity(it)
                }
            }
        }
        val times = looks.keys.associateWith { mutableListOf<Triple<Double, Double, Double>>() }
        repeat(ROUNDS) {
            for ((name, look) in looks) {
                context.on { armor.forEach { piece -> ItemLooks.set(piece, look) } }
                context.settle()
                times.getValue(name) += measure()
                if (it == 0) context.shot("trims-$count-${name.filter(Char::isLetter)}")
            }
        }
        for ((name, rounds) in times) {
            fun middle(part: (Triple<Double, Double, Double>) -> Double) = rounds.map(part).sorted()[ROUNDS / 2]
            println(
                "TRIMS $count players, %-30s frame %.3f ms, gpu %.3f ms, lookups %.4f ms".format(
                    name,
                    middle { it.first },
                    middle { it.second },
                    middle { it.third } * count,
                ),
            )
        }
        context.on { game -> all.forEach { game.level!!.removeEntity(it.id, Entity.RemovalReason.DISCARDED) } }
    }

    /** The middle frame, what the graphics card needs of it, and the lookups of the four pieces of one player. */
    private fun measure(): Triple<Double, Double, Double> {
        context.on { Perf.restart() }
        var gpu = 0.0
        var samples = 0
        val end = System.nanoTime() + SECONDS * 1_000_000_000L
        while (System.nanoTime() < end) {
            context.waitTick()
            gpu += context.on { it.gpuUtilization / 100 * Perf.frames.millis(0.5) }
            samples++
        }
        val lookups = context.on { lookups(armor) }
        return Triple(context.on { Perf.frames.millis(0.5) }, gpu / samples, lookups)
    }

    private fun lookups(armor: List<ItemStack>): Double {
        val start = System.nanoTime()
        repeat(LOOKUPS) {
            armor.forEachIndexed { i, piece ->
                ItemLooks.of(piece)?.let {
                    TrimTextures.of(it, if (i == 2) LayerType.HUMANOID_LEGGINGS else LayerType.HUMANOID)
                }
            }
        }
        return (System.nanoTime() - start) / 1e6 / LOOKUPS
    }

    /** As the color wheel does it: a new color each time. */
    private fun making() {
        val kinds = mapOf(
            "pattern of the game, still" to ItemLook(trim = "silence gold"),
            "pattern of the game, moving" to ItemLook(trim = "silence gold", trimMoves = true),
            "512x256 file, still" to ItemLook(trim = "silence gold", trimFile = "Wide"),
            "512x256 file, moving colors" to ItemLook(trim = "silence gold", trimFile = "Wide", trimMoves = true),
            "512x4096 file, 16 frames" to ItemLook(trim = "silence gold", trimFile = "Tall"),
        )
        for ((name, look) in kinds) {
            val times = (0 until MADE).map { color ->
                context.on {
                    val start = System.nanoTime()
                    TrimTextures.of(look.copy(trimColors = listOf(color * 1000)), LayerType.HUMANOID)
                    (System.nanoTime() - start) / 1e6
                }
            }
            val most = context.on { TrimTextures.pixels } * 4 / 1024.0 / 1024
            println(
                "MAKING %-30s %.2f ms, slowest %.2f; all kept take %.1f MB"
                    .format(name, times.sorted()[MADE / 2], times.max(), most),
            )
        }
    }

    private companion object {
        val GRAYS = listOf(224, 192, 160, 128, 96, 64)
        const val ROW = 5
        const val ROUNDS = 3
        const val SECONDS = 3
        const val LOOKUPS = 20_000
        const val MADE = 80
    }
}
