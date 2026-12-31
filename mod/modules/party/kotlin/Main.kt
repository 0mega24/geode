package dev.omega24.geode.module.party

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Channel
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Message
import dev.omega24.geode.game.Party
import dev.omega24.geode.game.PlayerChat
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.Waypoints.waypoints
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3

/** Places that people write become waypoints, and what a party member asks for becomes a button for you. */
class Main : Module() {
    override val page = SettingsPage.CHAT
    override val title = "Party and shared waypoints"
    override val help = "/geode coords, /geode ping"

    private class Shared(val point: Waypoint, val until: Long) {
        private var wasAway = false

        /** One that was near from the start stays until you were away from it once, or you would never see it. */
        fun isThere(me: Vec3): Boolean {
            val isNear = point.middle.distanceTo(me) <= ARRIVED
            if (!isNear) wasAway = true
            return isNear && wasAway
        }
    }

    override fun Scope.start() {
        val from by setting("from", "Waypoints from", "party", Kind.Choice(listOf("all", "party", "off")))
        val blocked by setting("blocked", "Never from these players", "", BLOCKED)
        val time by setting("time", "Waypoint stays", 120, Kind.Number(30..600, 30, " s"))
        val key by setting("key", "Send coordinates key", "", Kind.Key)
        val to by setting("to", "Send to", "party", Kind.Choice(COMMANDS.keys.toList()))
        val buttons by switch("buttons", "!warp and !inv buttons", false)
        val way by switch("way", "Path to party waypoints")
        val ping by setting("ping", "Send looked-at block key", "", Kind.Key)
        var shared = emptyList<Shared>()
        var led: Shared? = null
        val flood = Flood()

        fun send(): String {
            val at = Minecraft.getInstance().player?.blockPosition() ?: return "§cYou are nowhere"
            return if (Chats.send("/${COMMANDS.getValue(to)} ${Coordinates.write(at)}")) "" else "§cNot sent"
        }

        /** A far place too, as it is what you see and not what you reach. */
        fun point(word: String): String {
            val game = Minecraft.getInstance()
            val player = game.player ?: return "§cYou are nowhere"
            val hit = player.pick(FAR, 1f, false) as? BlockHitResult
            if (hit == null || hit.type == HitResult.Type.MISS) return "§cNothing there within ${FAR.toInt()} blocks"
            val note = word.ifEmpty { "look here" }
            val line = "/${COMMANDS.getValue(to)} ${Coordinates.write(hit.blockPos)} $note"
            return if (Chats.send(line)) "" else "§cNot sent"
        }

        fun clear(): String {
            shared = emptyList()
            Waypoints.clear()
            return "§7No places from chat"
        }
        command(
            "coords",
            "sends where you are to the $to chat; clear takes the places from chat away",
            { if (it.isEmpty()) listOf("clear") else emptyList() },
        ) { if (it == "clear") clear() else send() }
        command("ping", "sends the place you look at to the $to chat, with a word if you like") { point(it) }
        GameEvents.key.listen {
            if (!Boards.place.inSkyBlock) return@listen
            if (it == key) send()
            if (it == ping) point("")
        }
        GameEvents.world.listen {
            shared = emptyList()
            led = null
        }
        GameEvents.tick.listen { game ->
            val now = Dates.now()
            led?.takeIf { it.until <= now }?.let {
                if (Waypoints.goal === it.point) Waypoints.clear()
                led = null
            }
            if (shared.isEmpty()) return@listen
            val here = game.player?.position() ?: return@listen
            shared = shared.filter { it.until > now && !it.isThere(here) }
        }
        waypoints { shared.map { it.point } }

        Chats.heard.listen { message ->
            val talk = PlayerChat.read(message.plain) ?: return@listen
            val isParty = talk.channel == Channel.PARTY
            val isMe = talk.name == Minecraft.getInstance().user.name
            val at = if (from == "all" || (from == "party" && isParty)) Coordinates.read(talk.text) else null
            val isBlocked = BLOCKED.split(blocked).any { it.equals(talk.name, ignoreCase = true) }
            if (at != null && !isMe && !isBlocked && flood.lets(talk.name, at, Dates.now())) {
                val until = Dates.now() + time * 1000L
                if (way && isParty) {
                    shared = shared.filter { it.point.name != talk.name }
                    val name = Coordinates.note(talk.text)?.let { "${talk.name}: $it" } ?: talk.name
                    led = Shared(Waypoints.mark(name, at, color = Theme.pink, untilThere = true), until)
                    return@listen
                }
                shared = shared.filter { it.point.name != talk.name } +
                    Shared(Waypoint(talk.name, at, if (isParty) Theme.pink else Theme.aqua), until)
            }
            val asked = if (buttons && isParty && !isMe) Asked.read(talk) else null
            if (asked != null && (Party.canLead || !asked.isForLeader)) add(message, asked)
        }
    }

    /** One click is one command, and it is yours; nothing is ever answered by itself. */
    private fun add(message: Message, asked: Asked) {
        val button = Theme.paint(" §8[§a${asked.title}§8]").copy().withStyle {
            it
                .withClickEvent(ClickEvent.RunCommand("/${asked.command}"))
                .withHoverEvent(HoverEvent.ShowText(Component.literal("/${asked.command}")))
        }
        message.shown = message.shown.copy().append(button)
    }

    private companion object {
        val BLOCKED = ListSetting("Add a player")
        const val ARRIVED = 6.0
        const val FAR = 120.0
        val COMMANDS = linkedMapOf("party" to "pc", "guild" to "gc", "co-op" to "cc", "all" to "ac")
    }
}

/** `x: 1, y: 2, z: 3`, as Patcher and most other mods write it. The reading is from SkyHanni (LGPL-2.1). */
object Coordinates {
    private val PATTERN = Regex("""x: ?(-?\d{1,5})(?:\.\d+)?,? y: ?(-?\d{1,3})(?:\.\d+)?,? z: ?(-?\d{1,5})""")
    private val BARE = Regex("""^(-?\d{1,5}),? (\d{1,3}),? (-?\d{1,5})$""")

    fun write(at: BlockPos) = "x: ${at.x}, y: ${at.y}, z: ${at.z}"

    /** What stands behind the numbers, as other mods put the area there and [write] a word. */
    fun note(text: String) = PATTERN
        .find(text)
        ?.let { text.substring(it.range.last + 1).trim(' ', '|', '-', ',') }
        ?.takeIf { it.isNotEmpty() && it.length <= 24 }

    fun read(text: String): BlockPos? {
        val (x, y, z) = (PATTERN.find(text) ?: BARE.find(text.trim()))?.destructured ?: return null
        return BlockPos(x.toInt(), y.toInt(), z.toInt()).takeIf { it.y in 0..256 }
    }
}

/** How many places one can send you; the rules and numbers are those of ChatCoordDetector in waypointer. */
class Flood {
    private val seen = HashMap<Pair<String, BlockPos>, Long>()
    private val times = ArrayDeque<Long>()

    /** False for the same place of the same player again, and for too many from all of them. */
    fun lets(name: String, at: BlockPos, now: Long): Boolean {
        seen.values.removeIf { now - it > SAME }
        times.removeAll { now - it >= WINDOW }
        if (name to at in seen || times.size >= MOST) return false
        seen[name to at] = now
        times += now
        return true
    }

    private companion object {
        const val SAME = 15_000L
        const val WINDOW = 30_000L
        const val MOST = 5
    }
}

/** What a member asks for with a word such as `!warp`; the words are from Odin (BSD-3) and NoFrills (GPL-3.0). */
class Asked(val title: String, val command: String, val isForLeader: Boolean = false) {
    companion object {
        private val NAME = Regex("""\w{3,16}""")

        fun read(talk: PlayerChat): Asked? {
            if (!talk.text.startsWith("!")) return null
            val words = talk.text
                .drop(1)
                .trim()
                .split(' ')
            val who = words.getOrNull(1)?.takeIf(NAME::matches)
            return when (words[0].lowercase()) {
                "warp", "w" -> Asked("warp", "p warp", isForLeader = true)
                "ai", "allinv", "allinvite" -> Asked("all invite", "p settings allinvite")
                "pt", "ptme", "transfer" -> (who ?: talk.name).let { Asked("transfer to $it", "p transfer $it", true) }
                "inv", "invite" -> who?.let { Asked("invite $it", "p invite $it") }
                "coords", "co" -> Asked("send coordinates", "geode coords")
                else -> null
            }
        }
    }
}
