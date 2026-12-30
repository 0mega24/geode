package dev.omega24.geode.test

import io.netty.buffer.ByteBuf
import io.netty.buffer.Unpooled
import io.netty.channel.Channel
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.InactivityFpsLimit
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ConnectScreen
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.multiplayer.ServerData
import net.minecraft.client.multiplayer.resolver.ServerAddress
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.Connection
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.VarInt
import net.minecraft.network.protocol.PacketType
import net.minecraft.network.protocol.common.CommonPacketTypes
import net.minecraft.network.protocol.configuration.ConfigurationPacketTypes
import net.minecraft.network.protocol.configuration.ConfigurationProtocols
import net.minecraft.network.protocol.cookie.CookiePacketTypes
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket
import net.minecraft.network.protocol.game.ClientboundSwingAnimationPacket
import net.minecraft.network.protocol.game.GamePacketTypes
import net.minecraft.network.protocol.game.GameProtocols
import net.minecraft.network.protocol.game.VecDeltaCodec
import net.minecraft.network.protocol.login.LoginPacketTypes
import net.minecraft.network.protocol.login.LoginProtocols
import net.minecraft.util.Mth
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.Vec3
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.io.path.bufferedWriter

/**
 * `play FILE FROM TO [1]`: a recording of ReplayMod with all packets of a visit, sent into this game by a server on
 * 127.0.0.1. What came before second FROM is sent at once, so the game stands as it stood then. Then each tick has the
 * packets of its 50 milliseconds, as fast as the PC can; with a 1 at the end as fast as it was, for films. The game stays
 * connected at second TO. What it sent itself is written to `sent.txt` in its folder: second, kind, length.
 */
class Raw(private val context: ClientGameTestContext) : (String) -> Any {
    override fun invoke(task: String): Any {
        val words = task.split(' ')
        val from = words.getOrNull(2)?.toInt() ?: 0
        val to = words.getOrNull(3)?.toInt() ?: (Int.MAX_VALUE / SECOND)
        val server = play(Path.of(words[1]), from * SECOND, to * SECOND, words.getOrNull(4) == "1")
        val left = server.left.entries.joinToString { (kind, number) -> "$number ${kind.id().path}" }
        return "${server.count} packets, left out: ${left.ifEmpty { "none" }}"
    }

    /** Plays the milliseconds [from] to [to]; [each] runs after every tick. */
    fun play(file: Path, from: Int, to: Int, isReal: Boolean = false, each: () -> Unit = {}): RawServer {
        val server = RawServer(file, from, to)
        usePack()
        val address = "127.0.0.1:${server.port}"
        context.runOnClient<RuntimeException> { game ->
            // Without a hand on the mouse for ten minutes it would draw, and here also tick, only ten times a second.
            game.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED)
            val data = ServerData("Recording", address, ServerData.Type.OTHER)
            ConnectScreen.startConnecting(TitleScreen(), game, ServerAddress.parseString(address), data, false, null)
        }
        var patient = false
        if (isReal) TestClock.real()
        try {
            while (server.isPlaying) {
                TestClock.paints = isReal || !server.isInGame
                if (server.isInGame) {
                    context.runOnClient<RuntimeException> { game ->
                        server.takeTick(game)
                    }
                }
                context.waitTick()
                if (!patient) patient = context.computeOnClient<Boolean, RuntimeException>(::waitForEver)
                each()
            }
        } finally {
            TestClock.paints = true
            TestClock.start()
        }
        server.failure?.let { throw it }
        context.waitTicks(SETTLE_TICKS)
        return server
    }

    /** The pack that the server asks for, as the game of the player left it on this PC. Nothing is loaded from the net. */
    private fun usePack() {
        val pack = System.getProperty("geode.pack") ?: return
        val isUsed =
            context.computeOnClient<Boolean, RuntimeException> { LOOKS in it.resourcePackRepository.selectedIds }
        if (!isUsed) looks(context, Path.of(pack))
    }

    /** A game that is frozen for minutes would else say that the server is silent. */
    private fun waitForEver(game: Minecraft): Boolean {
        val connection = game.connection?.connection ?: return false
        val channel = Connection::class.java.getDeclaredField("channel").apply { isAccessible = true }
        (channel.get(connection) as Channel).pipeline().remove("timeout")
        return true
    }

    private companion object {
        const val LOOKS = "file/looks.zip"
        const val SECOND = 1000
        const val SETTLE_TICKS = 5
    }
}

/** Plays the milliseconds [from] to [to] of [file] to the first game that connects. */
class RawServer(file: Path, private val from: Int, private val to: Int) {
    private val listener = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    private lateinit var socket: Socket
    private val answers = LinkedBlockingQueue<PacketType<*>>()
    private val self = Self()
    private val recording = Recording(file)

    /** From here on the game makes a tick only when it is told to, so what makes the state at the start takes none. */
    @Volatile
    var isInGame = false
        private set

    /** The game uses the packets of a bundle only once all are there, so it says nothing in the middle of one. */
    private var inBundle = false

    /** How many of each kind were never sent. */
    val left = HashMap<PacketType<*>, Int>()

    /** One for each tick whose packets were all sent, and one for each that the game used and may go on from. */
    private val sentTicks = Semaphore(0)
    private val usedTicks = Semaphore(0)

    private var hasStarted = false

    /** The kinds of packets that the game sent. */
    val sent: MutableSet<PacketType<*>> = ConcurrentHashMap.newKeySet()

    /** The milliseconds until the game stood as it stood at the start. */
    var readyMs = 0L
        private set

    @Volatile
    private var clock = 0.0
    val port get() = listener.localPort
    var count = 0
        private set

    @Volatile
    var failure: Throwable? = null
        private set

    @Volatile
    var isPlaying = true
        private set

    init {
        thread(name = "Raw server", isDaemon = true) {
            runCatching {
                socket = listener.use { it.accept() }
                thread(name = "Raw reader", isDaemon = true, block = ::read)
                play()
            }.onFailure { failure = IllegalStateException("stopped at second ${clock / 1000}", it) }
            isPlaying = false
        }
    }

    private fun play() {
        val world = lastWorld()
        await(LoginPacketTypes.SERVERBOUND_HELLO)
        val began = System.nanoTime()
        var unread = 0
        recording.pieces { piece ->
            val time = piece.time
            if (time > to && !inBundle) return@pieces false
            if (time < from || (!hasStarted && inBundle)) {
                clock = time.toDouble()
                if (piece.kind in MOMENTS || (piece.kind in WORLD && count < world)) {
                    count++
                    return@pieces true
                }
                unread += piece.bytes.size
                if (unread > MOST_UNREAD && isInGame && !inBundle) {
                    catchUp()
                    unread = 0
                }
            } else {
                if (!hasStarted) {
                    if (isInGame) catchUp()
                    self.start()
                    // Geode reads the side bar and the tab list before the first message comes.
                    repeat(SETTLE) { nextTick() }
                    clock = from.toDouble()
                    readyMs = (System.nanoTime() - began) / 1_000_000
                    hasStarted = true
                }
                while (clock + TICK <= time && !inBundle) nextTick()
            }
            send(piece)
            count++
            true
        }
        catchUp()
    }

    /** Lets the game make one tick when it has used all that was sent. While it changes the server it makes its own. */
    private fun nextTick() {
        clock += TICK
        if (!isInGame) return
        catchUp()
        sentTicks.release()
        check(usedTicks.tryAcquire(ANSWER_S, TimeUnit.SECONDS)) { "the game makes no ticks" }
    }

    /** For the thread of the game: uses what comes until it has all of this tick, and then moves the player. */
    fun takeTick(game: Minecraft) {
        while (isPlaying && isInGame) {
            val hasAll = sentTicks.tryAcquire(1, TimeUnit.MICROSECONDS)
            game.packetProcessor().processQueuedPackets()
            if (!hasAll) continue
            self.act(game)
            return usedTicks.release()
        }
    }

    /** The number of the packet that opened the world of second [from]; the worlds before it are gone. */
    private fun lastWorld(): Int {
        var number = 0
        var found = 0
        recording.pieces { piece ->
            if (piece.kind == GamePacketTypes.CLIENTBOUND_LOGIN) found = number
            number++
            piece.time < from
        }
        return found
    }

    private fun send(piece: Piece) {
        val kind = piece.kind
        if (kind in NEVER || (kind == GamePacketTypes.CLIENTBOUND_SOUND && isOfMod(piece.body()))) {
            left.merge(kind, 1, Int::plus)
            return
        }
        if (kind == GamePacketTypes.CLIENTBOUND_LOGIN) {
            self.id = piece.body().readInt()
        }
        if (kind in SELF && self.took(piece)) return
        if (kind in MENUS) self.menuAt = piece.time
        if (kind == GamePacketTypes.CLIENTBOUND_BUNDLE_DELIMITER) inBundle = !inBundle
        write(piece.bytes)
        await(ANSWERS[kind] ?: return)
        isInGame = kind == ConfigurationPacketTypes.CLIENTBOUND_FINISH_CONFIGURATION
    }

    /** ReplayMod also writes the sounds that mods of the player made, and this game does not have those mods. */
    private fun isOfMod(packet: ByteBuf): Boolean {
        val number = VarInt.read(packet) - 1
        if (number < 0) return false
        val sound = BuiltInRegistries.SOUND_EVENT.byId(number)
        return sound?.location()?.namespace != "minecraft"
    }

    private fun write(bytes: ByteArray) {
        val frame = Unpooled.buffer(bytes.size + VarInt.MAX_VARINT_SIZE)
        VarInt.write(frame, bytes.size)
        frame.writeBytes(bytes)
        socket.getOutputStream().write(frame.array(), 0, frame.readableBytes())
    }

    /** Waits until the game has used all that was sent. */
    private fun catchUp() {
        val ping = Unpooled.buffer()
        VarInt.write(
            ping,
            Recording.GAME.entries
                .first { it.value == CommonPacketTypes.CLIENTBOUND_PING }
                .key,
        )
        ping.writeInt(OWN_PING)
        write(ByteArray(ping.readableBytes()).also(ping::readBytes))
        await(CommonPacketTypes.SERVERBOUND_PONG)
    }

    private fun await(kind: PacketType<*>) {
        while (true) {
            val answer = checkNotNull(answers.poll(ANSWER_S, TimeUnit.SECONDS)) { "no $kind from the game" }
            check(answer != LoginPacketTypes.CLIENTBOUND_LOGIN_DISCONNECT) { "the game left; its log says why" }
            if (answer == kind) return
        }
    }

    /** What the game says, until it leaves. */
    private fun read() = Path.of("sent.txt").bufferedWriter().use { file ->
        val input = DataInputStream(socket.getInputStream().buffered())
        var names: Map<Int, PacketType<*>>? = null
        try {
            while (true) {
                val packet = Unpooled.wrappedBuffer(ByteArray(length(input)).also(input::readFully))
                val length = packet.readableBytes()
                val id = VarInt.read(packet)
                if (names == null) {
                    // The first one says only where it wants to go.
                    names = Recording.names(LoginProtocols.SERVERBOUND_TEMPLATE)
                    continue
                }
                val kind = names[id] ?: error("unknown packet $id")
                if (kind == CommonPacketTypes.SERVERBOUND_PONG && packet.readInt() == OWN_PING) {
                    answers += kind
                    continue
                }
                sent += kind
                file.write("%.2f %s %d\n".format(clock / 1000, kind.id().path, length))
                file.flush()
                when (kind) {
                    LoginPacketTypes.SERVERBOUND_LOGIN_ACKNOWLEDGED,
                    GamePacketTypes.SERVERBOUND_CONFIGURATION_ACKNOWLEDGED,
                    -> names = Recording.names(ConfigurationProtocols.SERVERBOUND_TEMPLATE)

                    ConfigurationPacketTypes.SERVERBOUND_FINISH_CONFIGURATION,
                    -> names = Recording.names(GameProtocols.SERVERBOUND_TEMPLATE)

                    LoginPacketTypes.SERVERBOUND_HELLO -> Unit

                    else -> continue
                }
                answers += kind
            }
        } catch (_: java.io.IOException) {
            answers += LoginPacketTypes.CLIENTBOUND_LOGIN_DISCONNECT
            socket.close()
        }
    }

    private fun length(input: DataInputStream): Int {
        var value = 0
        var shift = 0
        do {
            val byte = input.readUnsignedByte()
            value = value or (byte and 127 shl shift)
            shift += 7
        } while (byte > 127)
        return value
    }

    private companion object {
        const val MOST_UNREAD = 8_000_000
        const val ANSWER_S = 60L
        const val TICK = 50
        const val SETTLE = 20
        const val OWN_PING = 0x6E0DE

        /** With these the game changes its table too, and it reads nothing more before it has said so. */
        val ANSWERS = mapOf<PacketType<*>, PacketType<*>>(
            LoginPacketTypes.CLIENTBOUND_LOGIN_FINISHED to LoginPacketTypes.SERVERBOUND_LOGIN_ACKNOWLEDGED,
            ConfigurationPacketTypes.CLIENTBOUND_FINISH_CONFIGURATION to
                ConfigurationPacketTypes.SERVERBOUND_FINISH_CONFIGURATION,
            GamePacketTypes.CLIENTBOUND_START_CONFIGURATION to GamePacketTypes.SERVERBOUND_CONFIGURATION_ACKNOWLEDGED,
        )

        /** They would send the game to another server, ask it for secrets, or make it load a pack. */
        val NEVER = setOf<PacketType<*>>(
            CommonPacketTypes.CLIENTBOUND_TRANSFER,
            CommonPacketTypes.CLIENTBOUND_STORE_COOKIE,
            CookiePacketTypes.CLIENTBOUND_COOKIE_REQUEST,
            CommonPacketTypes.CLIENTBOUND_RESOURCE_PACK_PUSH,
            CommonPacketTypes.CLIENTBOUND_RESOURCE_PACK_POP,
        )

        val MENUS = setOf<PacketType<*>>(
            GamePacketTypes.CLIENTBOUND_OPEN_SCREEN,
            GamePacketTypes.CLIENTBOUND_OPEN_SIGN_EDITOR,
            GamePacketTypes.CLIENTBOUND_OPEN_BOOK,
        )

        /** Nothing is left of them a moment later. */
        val MOMENTS = setOf<PacketType<*>>(
            GamePacketTypes.CLIENTBOUND_SOUND,
            GamePacketTypes.CLIENTBOUND_LEVEL_PARTICLES,
            GamePacketTypes.CLIENTBOUND_LEVEL_EVENT,
        )

        /** ReplayMod writes the own player as if it was another one. */
        val SELF = setOf<PacketType<*>>(
            GamePacketTypes.CLIENTBOUND_ADD_ENTITY,
            GamePacketTypes.CLIENTBOUND_MOVE_ENTITY_POS_ROT,
            GamePacketTypes.CLIENTBOUND_ENTITY_POSITION_SYNC,
            GamePacketTypes.CLIENTBOUND_ROTATE_HEAD,
            GamePacketTypes.CLIENTBOUND_SET_ENTITY_MOTION,
            GamePacketTypes.CLIENTBOUND_SET_EQUIPMENT,
            GamePacketTypes.CLIENTBOUND_SWING_ANIMATION,
        )

        /** Most of the bytes, and all of it goes with the world it is about. */
        val WORLD = SELF + setOf(
            GamePacketTypes.CLIENTBOUND_LEVEL_CHUNK_WITH_LIGHT,
            GamePacketTypes.CLIENTBOUND_FORGET_LEVEL_CHUNK,
            GamePacketTypes.CLIENTBOUND_SECTION_BLOCKS_UPDATE,
            GamePacketTypes.CLIENTBOUND_BLOCK_UPDATE,
            GamePacketTypes.CLIENTBOUND_BLOCK_DESTRUCTION,
            GamePacketTypes.CLIENTBOUND_BLOCK_EVENT,
            GamePacketTypes.CLIENTBOUND_BLOCK_ENTITY_DATA,
            GamePacketTypes.CLIENTBOUND_MOVE_ENTITY_POS,
            GamePacketTypes.CLIENTBOUND_MOVE_ENTITY_ROT,
            GamePacketTypes.CLIENTBOUND_SET_ENTITY_DATA,
            GamePacketTypes.CLIENTBOUND_REMOVE_ENTITIES,
            GamePacketTypes.CLIENTBOUND_ENTITY_EVENT,
            GamePacketTypes.CLIENTBOUND_HURT_ANIMATION,
            GamePacketTypes.CLIENTBOUND_SET_PASSENGERS,
        )
    }
}

/** Moves the player of this game as the one in the recording moved: place, look, hand, and when a menu was closed. */
private class Self {
    var id = 0
    var menuAt = NO_MENU
    private val place = VecDeltaCodec()
    private var look: Pair<Byte, Byte>? = null

    /** Until the world stands there is no player to move, so only the last of each kind waits; null after that. */
    private var waiting: MutableMap<String, (Minecraft) -> Unit>? = HashMap()

    /** What the player did in this tick. */
    private val acts = ConcurrentLinkedQueue<(Minecraft) -> Unit>()

    fun start() {
        acts += waiting.orEmpty().values
        waiting = null
    }

    fun act(game: Minecraft) {
        while (true) (acts.poll() ?: return)(game)
    }

    /** False when the packet is about somebody else. */
    fun took(piece: Piece): Boolean {
        val packet = piece.body()
        packet.markReaderIndex()
        if (VarInt.read(packet) != id) return false
        packet.resetReaderIndex()
        when (piece.kind) {
            GamePacketTypes.CLIENTBOUND_MOVE_ENTITY_POS_ROT -> {
                val move = ClientboundMoveEntityPacket.PosRot.STREAM_CODEC.decode(FriendlyByteBuf(packet))
                stand(move.positionDelta.decode(place).endPosition(), move.yRot to move.xRot, piece.time)
            }

            GamePacketTypes.CLIENTBOUND_ENTITY_POSITION_SYNC -> {
                val move = ClientboundEntityPositionSyncPacket.STREAM_CODEC.decode(FriendlyByteBuf(packet))
                stand(move.position.endPosition(), move.yRot to move.xRot, piece.time)
            }

            GamePacketTypes.CLIENTBOUND_ADD_ENTITY -> {
                VarInt.read(packet)
                packet.skipBytes(UUID_BYTES)
                VarInt.read(packet)
                place.base = Vec3(packet.readDouble(), packet.readDouble(), packet.readDouble())
            }

            GamePacketTypes.CLIENTBOUND_SET_EQUIPMENT -> {
                onClient("hand") { game ->
                    ClientboundSetEquipmentPacket.STREAM_CODEC
                        .decode(game.read(packet))
                        .slots
                        .firstOrNull { it.first == EquipmentSlot.MAINHAND }
                        ?.let { hold(game, it.second) }
                }
            }

            GamePacketTypes.CLIENTBOUND_SWING_ANIMATION -> {
                val swing = ClientboundSwingAnimationPacket.STREAM_CODEC.decode(packet)
                onClient("swing") { it.player?.swing(swing.hand, swing.animation, false) }
            }
        }
        return true
    }

    private fun stand(at: Vec3, look: Pair<Float, Float>, time: Int) {
        place.base = at
        // Nobody can look around with a menu open; the packet that closes it goes only to the server.
        // Most packets round the look to a byte, so a finer one is not yet another look.
        val rounded = Mth.packDegrees(look.first) to Mth.packDegrees(look.second)
        val closes = rounded != this.look && time - menuAt > LAST_TURN_MS
        if (closes) menuAt = NO_MENU
        this.look = rounded
        onClient("place") { game ->
            val player = game.player ?: return@onClient
            if (closes) game.gui.screen()?.onClose()
            player.setPos(at)
            player.yRot = look.first
            player.xRot = look.second
        }
    }

    private fun hold(game: Minecraft, stack: ItemStack) {
        val bag = game.player?.inventory ?: return
        if (ItemStack.isSameItemSameComponents(bag.selectedItem, stack)) return
        val slot = (0 until 9).firstOrNull { ItemStack.isSameItemSameComponents(bag.getItem(it), stack) } ?: return
        bag.selectedSlot = slot
    }

    private fun Minecraft.read(packet: ByteBuf) = RegistryFriendlyByteBuf(packet, connection!!.registryAccess())

    private fun onClient(kind: String, act: (Minecraft) -> Unit) {
        val before = waiting
        if (before == null) acts += act else before[kind] = act
    }

    private companion object {
        const val NO_MENU = Int.MAX_VALUE
        const val LAST_TURN_MS = 150
        const val UUID_BYTES = 16
    }
}
