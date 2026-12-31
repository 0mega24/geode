package dev.omega24.geode.test

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Incoming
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
 * would have seen. `scripts/game segments` does all of them.
 */
class SegmentTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val name = System.getProperty("geode.rows") ?: return
        val segment = Segment.ALL.first { it.name == name }
        check(segment.file.exists()) { "not cut yet: `test Cut` first" }
        context.window(WIDTH, HEIGHT, OWN_SCALE)
        val seen = Seen(context, segment)
        val wrong = try {
            val server = Raw(context).play(segment.file, 0, Int.MAX_VALUE, each = seen::look)
            println("Segment: $name was ready in ${server.readyMs} ms")
            seen.wrong() + (server.sent - BY_ITSELF)
                .map { "sent ${it.id().path} without a press" }
                .also { seen.tight() }
        } finally {
            seen.stop()
        }
        if (wrong.isNotEmpty()) {
            context.whole()
            context.takeScreenshot("segment-$name")
        }
        context.on { game ->
            game.level?.disconnect(Component.empty())
            game.disconnect(TitleScreen(), false)
        }
        val fault = segment.fault?.let { " (known: $it)" }.orEmpty()
        check(wrong.isEmpty()) { wrong.joinToString("; ") + fault }
        check(segment.fault == null) { "good now; close ${segment.fault} and take it out of the table" }
    }

    /** What Geode heard, showed and logged while a segment played. */
    private class Seen(private val context: ClientGameTestContext, private val segment: Segment) {
        private val scope = Scope("segments")
        private val said = segment.said.mapValues { 0 }.toMutableMap()
        private var menus = 0
        private var open = 0 to 0
        private var ticks = 0
        private val start = Util.getMillis()
        private var before = emptySet<String>()

        /** Parts that lie on each other, with the second at which they began. */
        private val overlaps = LinkedHashMap<String, Long>()
        private val sums = segment.sums.mapValues { 0 }.toMutableMap()
        private var shown = emptyMap<String, Int>()
        private val errors = ConcurrentLinkedQueue<String>()
        private val unfit = LinkedHashSet<String>()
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
                    Incoming.packet.listen { if (it is ClientboundOpenScreenPacket) menus++ }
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
            if (++ticks % TICKS == 0) overlaps()
            open = menu to if (menu == open.first) open.second + 1 else 0
            if (menu != 0 && open.second == FILLED) Fits.screen(context, context.on { Menus.title })
        }

        /** What is still there a second later did not only slide by. */
        private fun overlaps() {
            val now = context.on(Fits::parts).toSet()
            val second = (Util.getMillis() - start) / 1000
            (now intersect before).forEach { overlaps.putIfAbsent(it, second) }
            before = now
        }

        /** Tells in the log what does not fit at the end in a window with less room. It makes no row red: geode-alsx. */
        fun tight() {
            context.window(WIDTH, HEIGHT, TIGHT_SCALE)
            val wrong =
                context.on(Fits::parts) + listOfNotNull(runCatching { Fits.check(context) }.exceptionOrNull()?.message)
            println("Segment: ${segment.name} tight: ${wrong.joinToString("; ").ifEmpty { "good" }}")
            context.window(WIDTH, HEIGHT, OWN_SCALE)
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

        fun wrong(): List<String> {
            runCatching { Fits.check(context) }.onFailure { unfit += "${it.message}" }
            unfit += overlaps.map { (what, second) -> "second $second: $what" }
            runCatching { Fits.checkScreens() }.onFailure { unfit += "${it.message}" }
            val counted = said + sums + mapOf("menus" to menus)
            val truth = segment.said + segment.sums + mapOf("menus" to segment.menus)
            return truth
                .filter { (what, number) -> counted[what] != number }
                .map { (what, number) -> "${counted[what]} $what, not $number" } +
                shown
                    .filter { (words, number) -> segment.said[words] != number }
                    .map { (words, number) -> "the chat shows $number $words, not ${segment.said[words]}" } +
                errors.distinct().map { "error in the log: $it" } + unfit
        }
    }

    private companion object {
        const val LONGEST = 200
        const val TICKS = 20
        const val WIDTH = 1920
        const val HEIGHT = 1055

        /** The user plays with this one, in 640 to 351 units. The other has 480 to 264. */
        const val OWN_SCALE = 3
        const val TIGHT_SCALE = 4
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
