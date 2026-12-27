package dev.omega24.geode.module.party

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Channel
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Message
import dev.omega24.geode.game.Talk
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

/** Places that people write become waypoints, and what a party member asks for becomes a button for you. */
class Main : Module() {
    override val page = Page.CHAT
    override val title = "Party and coordinates"
    override val help = "Coordinates in chat become a waypoint. /geode coords sends yours, /geode ping what you look at"

    private class Shared(val point: Waypoint, val until: Long)

    override fun Scope.start() {
        val from by setting("from", "Waypoints from", "all", Kind.Choice(listOf("all", "party", "off")))
        val time by setting("time", "Waypoint stays for", 120, Kind.Number(30..600, 30, " s"))
        val key by setting("key", "Key that sends where you are", "", Kind.Key)
        val to by setting("to", "Send it to", "party", Kind.Choice(COMMANDS.keys.toList()))
        val buttons by switch("buttons", "Buttons for !warp, !inv and more", false)
        val way by switch("way", "Show the way to a place from party chat")
        val ping by setting("ping", "Key that sends the place you look at", "", Kind.Key)
        var shared = emptyList<Shared>()
        var led: Shared? = null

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
        Incoming.key.listen {
            if (!Boards.place.inSkyBlock) return@listen
            if (it == key) send()
            if (it == ping) point("")
        }
        Incoming.world.listen {
            shared = emptyList()
            led = null
        }
        Incoming.tick.listen { game ->
            val now = System.currentTimeMillis()
            led?.takeIf { it.until <= now }?.let {
                if (Waypoints.goal === it.point) Waypoints.clear()
                led = null
            }
            if (shared.isEmpty()) return@listen
            val here = game.player?.position() ?: return@listen
            shared = shared.filter { it.until > now && it.point.middle.distanceTo(here) > ARRIVED }
        }
        waypoints { shared.map { it.point } }

        Chats.heard.listen { message ->
            val talk = Talk.read(message.plain) ?: return@listen
            val isParty = talk.channel == Channel.PARTY
            val isMe = talk.name == Minecraft.getInstance().user.name
            val at = if (from == "all" || (from == "party" && isParty)) Coordinates.read(talk.text) else null
            if (at != null && !isMe) {
                val until = System.currentTimeMillis() + time * 1000L
                if (way && isParty) {
                    shared = shared.filter { it.point.name != talk.name }
                    val name = Coordinates.note(talk.text)?.let { "${talk.name}: $it" } ?: talk.name
                    led = Shared(Waypoints.mark(name, at, color = Theme.pink, untilThere = true), until)
                    return@listen
                }
                shared = shared.filter { it.point.name != talk.name } +
                    Shared(Waypoint(talk.name, at, if (isParty) Theme.pink else Theme.aqua), until)
            }
            if (buttons && isParty && !isMe) Asked.read(talk)?.let { add(message, it) }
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

/** What a member asks for with a word such as `!warp`; the words are from Odin (BSD-3) and NoFrills (GPL-3.0). */
class Asked(val title: String, val command: String) {
    companion object {
        private val NAME = Regex("""\w{3,16}""")

        fun read(talk: Talk): Asked? {
            if (!talk.text.startsWith("!")) return null
            val words = talk.text
                .drop(1)
                .trim()
                .split(' ')
            val who = words.getOrNull(1)?.takeIf(NAME::matches)
            return when (words[0].lowercase()) {
                "warp", "w" -> Asked("warp", "p warp")
                "ai", "allinv", "allinvite" -> Asked("all invite", "p settings allinvite")
                "pt", "ptme", "transfer" -> Asked("transfer to ${who ?: talk.name}", "p transfer ${who ?: talk.name}")
                "inv", "invite" -> who?.let { Asked("invite $it", "p invite $it") }
                "coords", "co" -> Asked("send coordinates", "geode coords")
                else -> null
            }
        }
    }
}
