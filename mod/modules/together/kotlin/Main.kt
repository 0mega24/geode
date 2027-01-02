package dev.omega24.geode.module.together

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.LookedAt
import dev.omega24.geode.game.Party
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints.waypoints
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.together.Finds
import dev.omega24.geode.together.Ping
import net.hypixel.modapi.HypixelModAPI
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket
import net.hypixel.modapi.packet.impl.serverbound.ServerboundPartyInfoPacket
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.core.BlockPos
import java.io.IOException
import java.net.URI
import java.util.UUID
import kotlin.io.path.writeText

/** Secrets, pings and goals with your party, over a server that somebody hosts and you name. Nothing goes there before your yes. */
class Main : Module() {
    override val help = "/geode party-share"
    override val onByDefault get() = false
    override val screen = ::page

    private val game = Minecraft.getInstance()
    private val names = HashMap<String, String>()
    private var kept: Kept? = null

    /** Something was set or answered, so the line is made anew. */
    private var isNew = true
    private var isDeleting = false

    /** You are at the settings now, so the window may open. At a start of the game one line in the chat is enough. */
    private var mayAsk = false
    private var asks = false
    private var pings = emptyList<Ping>()
    private var points = emptyList<Waypoint>()

    val place = Place("${game.user.profileId}")
    var server: URI? = null
        private set

    /** Null without a server or your yes, and when there is nobody to share with. */
    var sharing: Sharing? = null
        private set

    /** Goals wait for the items, as no other word of a player gets in. */
    var lacksItems = false
        private set

    /** What came of your last wish about your data. */
    var answer = emptyList<String>()
        private set

    override fun Scope.start() {
        val address by setting("address", "", Kind.Text) { isNew = true }
        val secrets by setting("secrets", PARTY, WITH)
        val shownPings by setting("pings", PARTY, WITH)
        val goals by setting("goals", PARTY, WITH)
        val ping by setting("ping", "", Kind.Key)
        isNew = true
        mayAsk = game.player != null
        HypixelModAPI.getInstance().subscribeToEventPacket(ClientboundLocationPacket::class.java)
        GameEvents.hypixel.listen {
            place.hear(it)
            sharing?.enter(place.run)
        }
        GameEvents.world.listen {
            if (it == null) place.leave()
            sharing?.enter(place.run)
        }
        GameEvents.tick.listen {
            if (game.player == null) return@listen
            val hasItems = SkyItems.catalog != null
            lacksItems = goals == PARTY && !hasItems
            if (!isDeleting) {
                if (isNew) renew(address)
                val choices = Choices(secrets == PARTY, shownPings == PARTY, goals == PARTY && hasItems)
                if (sharing?.choices != choices) share(choices)
            }
            tick()
        }
        GameEvents.key.listen { if (it == ping) point().takeIf(String::isNotEmpty)?.let(Chats::tell) }
        Finds.seen.listen { fact -> sharing?.takeIf { it.choices.hasSecrets }?.line?.see(fact) }
        Session.gained.listen { if (it.kind == "item") sharing?.gained(it.name, it.amount.toLong()) }
        waypoints { points }
        command("party-share", "what you share with your party, and your data") {
            game.schedule { game.gui.setScreen(page(null)) }
            ""
        }
        onStop(::end)
    }

    private fun end() {
        sharing?.close()
        sharing = null
        kept = null
        server = null
        asks = false
        points = emptyList()
        pings = emptyList()
        answer = emptyList()
        names.clear()
        place.leave()
    }

    private fun page(parent: Screen?): Screen =
        server?.takeIf { kept?.isAllowed == false }?.let { ConsentScreen(this, it, parent) }
            ?: ShareScreen(this, parent)

    private fun renew(address: String) {
        isNew = false
        sharing?.close()
        sharing = null
        val new = serverOf(address)
        server = new
        if (new == null && address.isNotEmpty()) Chats.tell("§cNot a server address: §f$address")
        kept = new?.let { Kept(dataDir.resolve("together"), it) }
        if (kept?.isAllowed == false) ask()
        mayAsk = true
    }

    private fun share(choices: Choices) {
        sharing?.close()
        sharing = null
        val (server, kept) = (server ?: return) to (kept?.takeIf { it.isAllowed } ?: return)
        if (!choices.isNothing) sharing = Sharing(server, kept, Mojang(game), choices).apply { enter(place.run) }
    }

    private fun ask() {
        asks = mayAsk
        if (!mayAsk) Chats.tell("§eSharing waits for your answer: §f/geode party-share")
    }

    private fun tick() {
        if (asks && game.gui.screen() == null) {
            asks = false
            game.gui.setScreen(page(null))
        }
        val sharing = sharing ?: return
        place.look(Party.names) { HypixelModAPI.getInstance().sendPacket(ServerboundPartyInfoPacket()) }
        sharing.tick()
        val now = if (sharing.choices.hasPings) sharing.line.facts.pings else emptyList()
        if (now == pings) return
        pings = now
        points = now.map { Waypoint(nameOf(it.from), BlockPos(it.x, it.y, it.z), Theme.pink) }
    }

    private fun point(): String {
        val line = sharing?.takeIf { it.choices.hasPings }?.line ?: return "§cYou share no pings"
        if (line.facts.run == null) return "§cNot sent: Hypixel has not said where you are"
        val at = LookedAt.block() ?: return LookedAt.NOTHING
        line.facts.point(at.x, at.y, at.z)
        return ""
    }

    /** As the tab list had it last; the server only knows accounts. */
    fun nameOf(account: String): String {
        val info = game.connection?.getPlayerInfo(UUID.fromString(account))
        if (info != null) names[account] = info.profile.name()
        return names[account] ?: "Party member"
    }

    fun agree() {
        kept?.allow(Dates.now())
        isNew = true
    }

    fun stop() {
        Modules.set(id, false)
    }

    fun read() = wish { OwnData.words(it.read()) }

    fun copy() {
        val to = kept?.copy ?: return
        wish {
            to.writeText(it.read())
            listOf("§7Saved as §f$to")
        }
    }

    /** The line goes first, or it would sign in again and bring the keys back. */
    fun delete() {
        val kept = kept ?: return
        sharing?.close()
        sharing = null
        isDeleting = true
        wish({ isDone ->
            isDeleting = false
            if (isDone) {
                kept.forget()
                Chats.tell("§aAll is deleted on the server and on this PC. §7Sharing is off")
                stop()
            }
        }) {
            it.delete()
            emptyList()
        }
    }

    private fun wish(then: (isDone: Boolean) -> Unit = {}, ask: (OwnData) -> List<String>) {
        fun done(isDone: Boolean, said: List<String>) {
            answer = said
            then(isDone)
        }
        val (server, token) = server to kept?.token
        if (server == null || token == null) {
            return done(false, listOf("§cNot signed in. §7Join SkyBlock, so the server knows that it is you"))
        }
        answer = listOf("§7Asks the server..")
        Thread.ofVirtual().name("geode-own-data").start {
            val (isDone, said) = try {
                true to ask(OwnData(server, token))
            } catch (e: IOException) {
                false to listOf("§cThat did not work: §7${e.message.orEmpty()}")
            } catch (e: IllegalArgumentException) {
                false to listOf("§c${e.message.orEmpty()}")
            }
            game.execute { done(isDone, said) }
        }
    }

    private companion object {
        const val PARTY = "party"
        val WITH = Kind.Choice(listOf("nobody", PARTY))
    }
}
