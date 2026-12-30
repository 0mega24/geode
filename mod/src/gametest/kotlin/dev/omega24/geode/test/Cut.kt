package dev.omega24.geode.test

import io.netty.buffer.ByteBuf
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.core.BlockPos
import net.minecraft.core.SectionPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.VarInt
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.network.protocol.PacketType
import net.minecraft.network.protocol.common.CommonPacketTypes
import net.minecraft.network.protocol.configuration.ConfigurationPacketTypes
import net.minecraft.network.protocol.game.GamePacketTypes
import net.minecraft.network.protocol.login.LoginPacketTypes
import net.minecraft.world.inventory.MenuType
import net.minecraft.world.level.ChunkPos
import java.io.DataOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.moveTo
import kotlin.io.path.outputStream

/**
 * `test Cut`, or `test Cut shops friends`: cuts the segments out of the recordings on this PC. Each file plays like a
 * whole recording. What made the state at its start has the time -1, and only what is still true then is in it.
 */
class Cut : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val names = System.getProperty("geode.rows") ?: return
        val wanted = Segment.ALL.filter { names.isEmpty() || it.name in names.split(' ') }
        Files.createDirectories(Segment.FOLDER, PosixFilePermissions.asFileAttribute(OWNER))
        val wrong = wanted.groupBy { it.of }.flatMap { (file, all) -> cut(Segment.recording(file), all) }
        println("Cut: ${wanted.size} segments. Other numbers than in the table: $wrong")
        check(wrong.isEmpty()) { "other numbers than in the table: $wrong" }
    }

    /** What the packets say otherwise than the table. */
    private fun cut(file: Path, segments: List<Segment>): List<String> {
        val waiting = segments.sortedBy { it.from }.toMutableList()
        val open = ArrayList<Open>()
        val wrong = ArrayList<String>()
        val state = State()
        var inBundle = false
        Recording(file).pieces { piece ->
            if (!inBundle) {
                open.filter { piece.time > it.segment.to * SECOND }.forEach {
                    wrong += it.close()
                    open -= it
                }
                while (waiting.isNotEmpty() && piece.time >= waiting[0].from * SECOND) {
                    open += Open(waiting.removeFirst(), state.pieces())
                }
            }
            if (piece.kind == GamePacketTypes.CLIENTBOUND_BUNDLE_DELIMITER) inBundle = !inBundle
            open.forEach { it.add(piece) }
            state.add(piece)
            open.isNotEmpty() || waiting.isNotEmpty()
        }
        return wrong + open.flatMap { it.close() }
    }

    private companion object {
        const val SECOND = 1000
        val OWNER = PosixFilePermissions.fromString("rwx------")
    }

    /** A segment while it is written. */
    private class Open(val segment: Segment, state: List<Piece>) {
        private val part = segment.file.resolveSibling("${segment.name}.part")
        private val zip = ZipOutputStream(part.outputStream().buffered())
        private val out = DataOutputStream(zip)
        private val said = segment.said.mapValues { 0 }.toMutableMap()
        private var menus = 0

        init {
            zip.putNextEntry(ZipEntry("metaData.json"))
            out.writeBytes("""{"duration": ${(segment.to - segment.from) * SECOND}}""")
            zip.putNextEntry(ZipEntry(Recording.PACKETS))
            state.forEach { write(BEFORE, it.bytes) }
            println(
                "Cut: ${segment.name} starts with ${state.size} packets, ${state.sumOf { it.bytes.size } / 1024} KB",
            )
        }

        fun add(piece: Piece) {
            write(piece.time - segment.from * SECOND, piece.bytes)
            if (piece.kind == GamePacketTypes.CLIENTBOUND_OPEN_SCREEN) menus++
            if (piece.kind != GamePacketTypes.CLIENTBOUND_SYSTEM_CHAT) return
            val body = piece.body()
            val text = ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC.decode(body).string
            val isOverlay = body.readBoolean()
            if (!isOverlay) said.keys.filter { it in text }.forEach { said.merge(it, 1, Int::plus) }
        }

        private fun write(time: Int, bytes: ByteArray) {
            out.writeInt(time)
            out.writeInt(bytes.size)
            out.write(bytes)
        }

        fun close(): List<String> {
            out.close()
            part.moveTo(segment.file, StandardCopyOption.REPLACE_EXISTING)
            val counted = said + ("menus" to menus)
            return (segment.said + ("menus" to segment.menus))
                .filter { (what, number) -> counted[what] != number }
                .map { (what, number) -> "${segment.name}: ${counted[what]} $what, not $number" }
        }

        private companion object {
            const val BEFORE = -1
        }
    }
}

/** What of all packets until now still counts: the last world without what left it, and of each value the last one. */
private class State {
    private val login = ArrayList<Piece>()
    private var configuration = ArrayList<Piece>()
    private val world = LinkedHashMap<Any, Piece>()

    /** The keys in [world] of all that goes together: an entity, its moves, a chunk, a boss bar, the bag. */
    private val groups = HashMap<Any, MutableSet<Any>>()
    private var isInWorld = false

    /** The number of the open menu and how many slots it has above the bag. */
    private var menu = 0 to 0

    fun pieces() = login + configuration + world.values

    fun add(piece: Piece) {
        when (piece.kind) {
            GamePacketTypes.CLIENTBOUND_START_CONFIGURATION -> {
                isInWorld = false
                configuration = ArrayList()
                world.clear()
                groups.clear()
            }

            ConfigurationPacketTypes.CLIENTBOUND_FINISH_CONFIGURATION -> {
                check(configuration.any { it.kind == ConfigurationPacketTypes.CLIENTBOUND_REGISTRY_DATA }) {
                    "the world at ${piece.time} ms goes on with the registries of the one before"
                }
                configuration += piece
                isInWorld = true
            }

            in MOMENTS -> {
                return
            }

            else -> {
                when {
                    isInWorld -> keep(piece)
                    piece.kind in LOGIN -> login += piece
                    else -> configuration += piece
                }
            }
        }
    }

    private fun put(piece: Piece, group: Any, what: Any = piece) {
        val key = group to what
        world.remove(key)
        world[key] = piece
        groups.getOrPut(group, ::HashSet) += key
    }

    private fun drop(group: Any) {
        groups.remove(group)?.forEach(world::remove)
    }

    /** In the place of the one before, because all that is not about a world came after a login and outlives it. */
    private fun login(piece: Piece) {
        groups.keys.filter { it is Entity || it is Moves || it is ChunkPos || it == BAG || it == LEVEL }.forEach(::drop)
        world[piece.kind] = piece
    }

    private fun keep(piece: Piece) {
        val body = piece.body()
        when (val kind = piece.kind) {
            GamePacketTypes.CLIENTBOUND_LOGIN -> {
                login(piece)
            }

            GamePacketTypes.CLIENTBOUND_RESPAWN,
            GamePacketTypes.CLIENTBOUND_GAME_EVENT,
            GamePacketTypes.CLIENTBOUND_PLAYER_POSITION,
            -> {
                put(piece, LEVEL)
            }

            in LAST -> {
                put(piece, kind)
            }

            in ENTITY -> {
                entity(piece, VarInt.read(body), body)
            }

            in BLOCK -> {
                block(piece, body)
            }

            GamePacketTypes.CLIENTBOUND_REMOVE_ENTITIES -> {
                repeat(VarInt.read(body)) {
                    val id = VarInt.read(body)
                    drop(Entity(id))
                    drop(Moves(id))
                }
            }

            GamePacketTypes.CLIENTBOUND_BOSS_EVENT -> {
                val bar = body.readLong() to body.readLong()
                val act = VarInt.read(body)
                if (act <= 1) drop(bar)
                if (act != 1) put(piece, bar, act)
            }

            GamePacketTypes.CLIENTBOUND_OPEN_SCREEN,
            GamePacketTypes.CLIENTBOUND_CONTAINER_SET_CONTENT,
            GamePacketTypes.CLIENTBOUND_CONTAINER_SET_SLOT,
            -> {
                bag(piece, VarInt.read(body), body)
            }

            else -> {
                put(piece, kind, piece)
            }
        }
    }

    private fun entity(piece: Piece, id: Int, body: ByteBuf) {
        when (piece.kind) {
            GamePacketTypes.CLIENTBOUND_ENTITY_POSITION_SYNC -> {
                drop(Moves(id))
                put(piece, Moves(id))
            }

            in MOVES -> {
                put(piece, Moves(id))
            }

            GamePacketTypes.CLIENTBOUND_SET_EQUIPMENT -> {
                val slot = body.readByte()
                // Below zero there are more of them in the packet.
                if (slot < 0) put(piece, Entity(id)) else put(piece, Entity(id), "slot $slot")
            }

            GamePacketTypes.CLIENTBOUND_ROTATE_HEAD,
            GamePacketTypes.CLIENTBOUND_SET_ENTITY_MOTION,
            GamePacketTypes.CLIENTBOUND_SET_PASSENGERS,
            -> {
                put(piece, Entity(id), piece.kind)
            }

            else -> {
                put(piece, Entity(id))
            }
        }
    }

    private fun block(piece: Piece, body: ByteBuf) {
        when (piece.kind) {
            GamePacketTypes.CLIENTBOUND_FORGET_LEVEL_CHUNK -> {
                drop(ChunkPos.unpack(body.readLong()))
            }

            GamePacketTypes.CLIENTBOUND_LEVEL_CHUNK_WITH_LIGHT -> {
                val chunk = ChunkPos(body.readInt(), body.readInt())
                drop(chunk)
                put(piece, chunk)
            }

            GamePacketTypes.CLIENTBOUND_SECTION_BLOCKS_UPDATE -> {
                val section = body.readLong()
                put(piece, ChunkPos(SectionPos.x(section), SectionPos.z(section)))
            }

            else -> {
                val at = BlockPos.of(body.readLong())
                put(piece, ChunkPos(at.x shr 4, at.z shr 4), piece.kind to at)
            }
        }
    }

    /**
     * No menu is open at the start, but what it changed in the bag stays: there the slots of the bag have other numbers.
     * shortcut: the whole content of a menu is not split, so a change of the bag that came only in that is lost.
     */
    private fun bag(piece: Piece, container: Int, body: ByteBuf) {
        when (piece.kind) {
            GamePacketTypes.CLIENTBOUND_OPEN_SCREEN -> {
                menu = container to CHESTS.indexOf(BuiltInRegistries.MENU.byId(VarInt.read(body))) * 9
            }

            GamePacketTypes.CLIENTBOUND_CONTAINER_SET_CONTENT -> {
                if (container != 0) return
                drop(BAG)
                put(piece, BAG)
            }

            else -> {
                VarInt.read(body)
                val slot = body.readShort().toInt()
                if (container == 0) return put(piece, BAG, slot)
                val own = slot - menu.second + FIRST_OF_BAG
                if (container != menu.first || menu.second <= 0 || own < FIRST_OF_BAG) return
                val item = ByteArray(body.readableBytes()).also(body::readBytes)
                val id = piece.bytes.copyOf(piece.bytes.size - piece.body().readableBytes())
                put(Piece(piece.time, piece.kind, id + byteArrayOf(0, 0, 0, own.toByte()) + item), BAG, own)
            }
        }
    }

    private data class Entity(val id: Int)

    private data class Moves(val id: Int)

    private companion object {
        const val BAG = "bag"
        const val LEVEL = "level"
        const val FIRST_OF_BAG = 9
        val LOGIN = setOf<PacketType<*>>(
            LoginPacketTypes.CLIENTBOUND_HELLO,
            LoginPacketTypes.CLIENTBOUND_LOGIN_COMPRESSION,
            LoginPacketTypes.CLIENTBOUND_CUSTOM_QUERY,
            LoginPacketTypes.CLIENTBOUND_LOGIN_FINISHED,
        )
        val CHESTS = listOf(
            null,
            MenuType.GENERIC_9x1,
            MenuType.GENERIC_9x2,
            MenuType.GENERIC_9x3,
            MenuType.GENERIC_9x4,
            MenuType.GENERIC_9x5,
            MenuType.GENERIC_9x6,
        )

        /** Nothing is left of them a moment later. Of a menu only the bag stays. */
        val MOMENTS = setOf<PacketType<*>>(
            GamePacketTypes.CLIENTBOUND_BUNDLE_DELIMITER,
            GamePacketTypes.CLIENTBOUND_SOUND,
            GamePacketTypes.CLIENTBOUND_SOUND_ENTITY,
            GamePacketTypes.CLIENTBOUND_STOP_SOUND,
            GamePacketTypes.CLIENTBOUND_LEVEL_PARTICLES,
            GamePacketTypes.CLIENTBOUND_LEVEL_EVENT,
            GamePacketTypes.CLIENTBOUND_EXPLODE,
            GamePacketTypes.CLIENTBOUND_ANIMATE,
            GamePacketTypes.CLIENTBOUND_SWING_ANIMATION,
            GamePacketTypes.CLIENTBOUND_HURT_ANIMATION,
            GamePacketTypes.CLIENTBOUND_DAMAGE_EVENT,
            GamePacketTypes.CLIENTBOUND_ENTITY_EVENT,
            GamePacketTypes.CLIENTBOUND_TAKE_ITEM_ENTITY,
            GamePacketTypes.CLIENTBOUND_BLOCK_EVENT,
            GamePacketTypes.CLIENTBOUND_BLOCK_DESTRUCTION,
            GamePacketTypes.CLIENTBOUND_BLOCK_CHANGED_ACK,
            GamePacketTypes.CLIENTBOUND_CHUNK_BATCH_START,
            GamePacketTypes.CLIENTBOUND_CHUNK_BATCH_FINISHED,
            GamePacketTypes.CLIENTBOUND_COMMAND_SUGGESTIONS,
            GamePacketTypes.CLIENTBOUND_SYSTEM_CHAT,
            GamePacketTypes.CLIENTBOUND_PLAYER_CHAT,
            GamePacketTypes.CLIENTBOUND_DISGUISED_CHAT,
            GamePacketTypes.CLIENTBOUND_SET_ACTION_BAR_TEXT,
            GamePacketTypes.CLIENTBOUND_SET_TITLE_TEXT,
            GamePacketTypes.CLIENTBOUND_SET_SUBTITLE_TEXT,
            GamePacketTypes.CLIENTBOUND_SET_TITLES_ANIMATION,
            GamePacketTypes.CLIENTBOUND_CLEAR_TITLES,
            GamePacketTypes.CLIENTBOUND_CONTAINER_CLOSE,
            GamePacketTypes.CLIENTBOUND_CONTAINER_SET_DATA,
            GamePacketTypes.CLIENTBOUND_SET_CURSOR_ITEM,
            GamePacketTypes.CLIENTBOUND_OPEN_SIGN_EDITOR,
            GamePacketTypes.CLIENTBOUND_OPEN_BOOK,
            CommonPacketTypes.CLIENTBOUND_PING,
            CommonPacketTypes.CLIENTBOUND_KEEP_ALIVE,
        )

        /** Each one says all, so only the last counts. */
        val LAST = setOf<PacketType<*>>(
            GamePacketTypes.CLIENTBOUND_SET_TIME,
            GamePacketTypes.CLIENTBOUND_SET_HEALTH,
            GamePacketTypes.CLIENTBOUND_SET_EXPERIENCE,
            GamePacketTypes.CLIENTBOUND_SET_HELD_SLOT,
            GamePacketTypes.CLIENTBOUND_SET_CHUNK_CACHE_CENTER,
            GamePacketTypes.CLIENTBOUND_SET_CHUNK_CACHE_RADIUS,
            GamePacketTypes.CLIENTBOUND_SET_DEFAULT_SPAWN_POSITION,
            GamePacketTypes.CLIENTBOUND_PLAYER_ABILITIES,
            GamePacketTypes.CLIENTBOUND_TAB_LIST,
            GamePacketTypes.CLIENTBOUND_COMMANDS,
        )

        /** Steps from the place before. A place that is whole makes an end of them. */
        val MOVES = setOf<PacketType<*>>(
            GamePacketTypes.CLIENTBOUND_MOVE_ENTITY_POS,
            GamePacketTypes.CLIENTBOUND_MOVE_ENTITY_POS_ROT,
            GamePacketTypes.CLIENTBOUND_MOVE_ENTITY_ROT,
            GamePacketTypes.CLIENTBOUND_TELEPORT_ENTITY,
        )

        /** They begin with the number of the entity. */
        val ENTITY = MOVES + setOf(
            GamePacketTypes.CLIENTBOUND_ADD_ENTITY,
            GamePacketTypes.CLIENTBOUND_ENTITY_POSITION_SYNC,
            GamePacketTypes.CLIENTBOUND_ROTATE_HEAD,
            GamePacketTypes.CLIENTBOUND_SET_ENTITY_MOTION,
            GamePacketTypes.CLIENTBOUND_SET_ENTITY_DATA,
            GamePacketTypes.CLIENTBOUND_SET_EQUIPMENT,
            GamePacketTypes.CLIENTBOUND_SET_PASSENGERS,
            GamePacketTypes.CLIENTBOUND_UPDATE_ATTRIBUTES,
            GamePacketTypes.CLIENTBOUND_UPDATE_MOB_EFFECT,
            GamePacketTypes.CLIENTBOUND_REMOVE_MOB_EFFECT,
        )
        val BLOCK = setOf<PacketType<*>>(
            GamePacketTypes.CLIENTBOUND_BLOCK_UPDATE,
            GamePacketTypes.CLIENTBOUND_BLOCK_ENTITY_DATA,
            GamePacketTypes.CLIENTBOUND_LEVEL_CHUNK_WITH_LIGHT,
            GamePacketTypes.CLIENTBOUND_FORGET_LEVEL_CHUNK,
            GamePacketTypes.CLIENTBOUND_SECTION_BLOCKS_UPDATE,
        )
    }
}
