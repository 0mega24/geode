package dev.omega24.geode.test

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Menus
import dev.omega24.geode.hud.ChatBox
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.PacketType
import net.minecraft.network.protocol.common.CommonPacketTypes
import net.minecraft.network.protocol.configuration.ConfigurationPacketTypes
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket
import net.minecraft.network.protocol.game.GamePacketTypes
import net.minecraft.network.protocol.login.LoginPacketTypes
import net.minecraft.util.Util
import org.apache.logging.log4j.Level
import org.apache.logging.log4j.LogManager
import org.apache.logging.log4j.core.LogEvent
import org.apache.logging.log4j.core.Logger
import org.apache.logging.log4j.core.appender.AbstractAppender
import org.apache.logging.log4j.core.config.Property
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.io.path.exists

/**
 * `own SegmentTest shops`: plays a segment that `test Cut` made, with the settings of the user, and looks at what they
 * would have seen. `test` and `strip` in place of `own` take those settings, and then only the layout counts.
 * `scripts/game segments` does all of them.
 */
class SegmentTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val name = System.getProperty("geode.rows") ?: return
        val segment = Segment.ALL.first { it.name == name }
        check(segment.file.exists()) { "not cut yet: `test Cut` first" }
        context.window(WIDTH, HEIGHT, SIZES.first().scale)
        val seen = Seen(context, segment)
        val wrong = try {
            val server = Raw(context).play(segment.file, 0, Int.MAX_VALUE, each = seen::look)
            println("Segment: $name was ready in ${server.readyMs} ms")
            val heard = if (SETUP == "mine") seen.heard() else emptyList()
            heard + seen.unfit() + (server.sent - BY_ITSELF).map { "sent ${it.id().path} without a press" }
        } finally {
            seen.stop()
        }
        if (wrong.isNotEmpty()) {
            context.whole()
            context.takeScreenshot("segment-$SETUP-$name")
        }
        context.on { game ->
            game.level?.disconnect(Component.empty())
            game.disconnect(TitleScreen(), false)
        }
        val known = segment.fault.takeIf { SETUP == "mine" }
        val fault = known?.let { " (known: $it)" }.orEmpty()
        check(wrong.isEmpty()) { wrong.joinToString("; ") + fault }
        check(known == null) { "good now; close $known and take it out of the table" }
    }

    /** What Geode heard, showed and logged while a segment played. */
    private class Seen(private val context: ClientGameTestContext, private val segment: Segment) {
        private val scope = Scope("segments")
        private val said = segment.said.mapValues { 0 }.toMutableMap()
        private var menus = 0
        private var open = 0 to 0
        private var ticks = 0
        private val start = Util.getMillis()

        /** The window has one size for some looks and then the other; a menu is only looked at in the first. */
        private var size = SIZES.first()
        private var looks = 0
        private var before = emptySet<String>()

        /** What did not fit, with the second at which it began. */
        private val wrong = LinkedHashMap<String, Long>()
        private val sums = segment.sums.mapValues { 0 }.toMutableMap()
        private var shown = emptyMap<String, Int>()
        private val errors = ConcurrentLinkedQueue<String>()
        private val log = object : AbstractAppender("segments", null, null, true, Property.EMPTY_ARRAY) {
            override fun append(event: LogEvent) {
                val isOurs =
                    event.loggerName.startsWith("Geode") || OURS in event.thrown?.stackTraceToString().orEmpty()
                if (isOurs && event.level.isMoreSpecificThan(Level.ERROR)) {
                    errors += event.message.formattedMessage.take(LONGEST)
                }
            }
        }
        private val root = LogManager.getRootLogger() as Logger

        init {
            log.start()
            root.addAppender(log)
            context.on {
                with(scope) {
                    Chats.heard.listen { message ->
                        said.keys.filter { it in message.plain }.forEach { said.merge(it, 1, Int::plus) }
                    }
                    GameEvents.packet.listen { if (it is ClientboundOpenScreenPacket) menus++ }
                }
                Fits.start()
            }
        }

        fun look() {
            val menu = context.on { game ->
                ChatBox.all.forEach { line ->
                    for (kind in sums.keys) {
                        val told = Regex("^${kind}s?(?: x(\\d+))?: ").find(line.string) ?: continue
                        sums.merge(kind, told.groupValues[1].toIntOrNull() ?: 1, ::maxOf)
                    }
                }
                shown = segment.stays.associateWith { words ->
                    ChatBox.all
                        .map { it.string }
                        .filter { words in it }
                        .sumOf(::times)
                }
                (game.gui.screen() as? AbstractContainerScreen<*>)?.menu?.containerId ?: 0
            }
            open = menu to if (menu == open.first) open.second + 1 else 0
            if (menu != 0 && size != SIZES.first()) turn(SIZES.first())
            if (menu != 0 && open.second == FILLED) Fits.screen(context, context.on { Menus.title })
            if (++ticks % TICKS != 0) return
            layout()
            if (++looks % LOOKS == 0 && menu == 0) turn(SIZES.first { it != size })
        }

        private fun turn(new: Size) {
            size = new
            before = emptySet()
            // Not `window`, which waits some ticks: those would take packets.
            context.on { it.options.guiScale().set(new.scale) }
        }

        /** What is still there a second later did not only slide by. */
        private fun layout() {
            // The texts of an open menu count for the first part of the next picture.
            val texts = if (open.first == 0) context.on { Fits.texts() } else emptyList()
            val now = (context.on(Fits::parts) + texts).mapTo(HashSet()) { "$size: $it" }
            val second = (Util.getMillis() - start) / 1000
            (now intersect before).forEach { wrong.putIfAbsent(it, second) }
            before = now
        }

        /** The end of the segment in both sizes: all of it fits, and it stands still while nothing new comes. */
        private fun end() {
            for (new in SIZES) {
                turn(new)
                context.waitTicks(TICKS)
                val places = List(TICKS) {
                    context.waitTick()
                    context.on(Fits::places)
                }
                before = emptySet()
                layout()
                context.waitTicks(TICKS)
                layout()
                // One that comes or goes may move the others, once.
                for ((old, now) in places.zipWithNext().filter { (old, now) -> old.keys == now.keys }) {
                    val moved = old.keys.filter { it !in PASSING && old[it] != now[it] }
                    moved.forEach { wrong.putIfAbsent("$new: $it moves", (Util.getMillis() - start) / 1000) }
                }
            }
            turn(SIZES.first())
            context.settle()
        }

        /** Repeats stand in one line with their number behind it. */
        private fun times(line: String) = REPEATS
            .find(line)
            ?.groupValues
            ?.get(1)
            ?.toInt() ?: 1

        fun stop() {
            context.on {
                Fits.stop()
                scope.stop()
            }
            root.removeAppender(log)
        }

        /** What does not fit, each with the setup and the size. */
        fun unfit(): List<String> {
            end()
            val all = wrong.map { (what, second) -> "$SETUP $what, from second $second" }
            println("Segment: ${segment.name} in $SETUP: ${all.joinToString("; ").ifEmpty { "good" }}")
            return all + listOfNotNull(runCatching { Fits.checkScreens() }.exceptionOrNull()?.message)
        }

        fun heard(): List<String> {
            val counted = said + sums + mapOf("menus" to menus)
            val truth = segment.said + segment.sums + mapOf("menus" to segment.menus)
            return truth
                .filter { (what, number) -> counted[what] != number }
                .map { (what, number) -> "${counted[what]} $what, not $number" } +
                shown
                    .filter { (words, number) -> segment.said[words] != number }
                    .map { (words, number) -> "the chat shows $number $words, not ${segment.said[words]}" } +
                errors.distinct().map { "error in the log: $it" }
        }
    }

    private companion object {
        const val LONGEST = 200
        const val TICKS = 20
        const val LOOKS = 3
        const val WIDTH = 1920
        const val HEIGHT = 1055

        /** The user plays with the first one, in 640 to 351 units. The other has 480 to 264. */
        class Size(val scale: Int) {
            override fun toString() = "${WIDTH / scale}"
        }

        val SIZES = listOf(Size(3), Size(4))

        /** The settings that Shared.kt gave this test: `default`, `strip` or `mine`. */
        val SETUP: String get() = System.getProperty("geode.setup") ?: "default"

        /** These go by themselves after a while. */
        val PASSING = setOf("pickups", "notes", "alerts", "boss", "skill", "extras")
        const val OURS = "dev.omega24.geode"

        /** Ticks after which a menu has all its slots. */
        const val FILLED = 8
        val REPEATS = Regex(" x(\\d+)$")

        /** What Minecraft says to each server without a hand on the keys. Closing a menu or a sign is what the recording did. */
        val BY_ITSELF = setOf<PacketType<*>>(
            LoginPacketTypes.SERVERBOUND_HELLO,
            LoginPacketTypes.SERVERBOUND_LOGIN_ACKNOWLEDGED,
            LoginPacketTypes.SERVERBOUND_CUSTOM_QUERY_ANSWER,
            ConfigurationPacketTypes.SERVERBOUND_FINISH_CONFIGURATION,
            GamePacketTypes.SERVERBOUND_CONFIGURATION_ACKNOWLEDGED,
            ConfigurationPacketTypes.SERVERBOUND_SELECT_KNOWN_PACKS,
            CommonPacketTypes.SERVERBOUND_CLIENT_INFORMATION,
            CommonPacketTypes.SERVERBOUND_CUSTOM_PAYLOAD,
            CommonPacketTypes.SERVERBOUND_KEEP_ALIVE,
            CommonPacketTypes.SERVERBOUND_PONG,
            GamePacketTypes.SERVERBOUND_ACCEPT_TELEPORTATION,
            GamePacketTypes.SERVERBOUND_CHUNK_BATCH_RECEIVED,
            GamePacketTypes.SERVERBOUND_CLIENT_TICK_END,
            GamePacketTypes.SERVERBOUND_CONTAINER_CLOSE,
            GamePacketTypes.SERVERBOUND_MOVE_PLAYER_POS,
            GamePacketTypes.SERVERBOUND_MOVE_PLAYER_POS_ROT,
            GamePacketTypes.SERVERBOUND_MOVE_PLAYER_ROT,
            GamePacketTypes.SERVERBOUND_MOVE_PLAYER_STATUS_ONLY,
            GamePacketTypes.SERVERBOUND_PLAYER_ABILITIES,
            GamePacketTypes.SERVERBOUND_PLAYER_INPUT,
            GamePacketTypes.SERVERBOUND_PLAYER_LOADED,
            GamePacketTypes.SERVERBOUND_SET_CARRIED_ITEM,
            GamePacketTypes.SERVERBOUND_SIGN_UPDATE,
        )
    }
}
