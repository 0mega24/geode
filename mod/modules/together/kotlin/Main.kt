package dev.omega24.geode.module.together

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Boards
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
import dev.omega24.geode.together.ServerConnection.ConnectionState
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.core.BlockPos
import java.net.URI
import java.util.UUID
import kotlin.io.path.writeText

/** Secrets, pings and goals with your party, over a server that somebody hosts and you name. Nothing goes there before your yes. */
class Main : Module() {
    override val help = "/geode party-share"
    override val commands = listOf("party-share")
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

    /** The accounts of the others. */
    val party get() = Party.accounts.map { "$it" }.toSet()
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
        GameEvents.world.listen { if (it == null) sharing?.enter(null) }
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
    }

    private fun page(parent: Screen?): Screen =
        server?.takeIf { kept?.isAllowed == false }?.let { ConsentScreen(this, it, kept?.behind.orEmpty(), parent) }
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
        if (!choices.isNothing) sharing = Sharing(server, kept, Mojang(game), choices)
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
        val sharing = sharing?.takeUnless(::isOver) ?: return
        Boards.told?.let { sharing.enter(runAt(it, party)) }
        sharing.tick()
        val now = if (sharing.choices.hasPings) sharing.line.facts.pings else emptyList()
        if (now == pings) return
        pings = now
        points = now.map { Waypoint(nameOf(it.from), BlockPos(it.x, it.y, it.z), Theme.pink) }
    }

    /** The server knows nothing of you any more, or has to tell you more before your yes counts. Both ask you anew. */
    private fun isOver(sharing: Sharing): Boolean {
        val kept = kept ?: return false
        when (sharing.line.state) {
            ConnectionState.DELETED -> {
                kept.forget()
                Chats
                    .tell(
                        "§eThe server has nothing of you any more: you deleted all on another PC, or did not play for 30 days. This PC forgot it too",
                    )
                mayAsk = false
            }

            ConnectionState.BEHIND -> {
                mayAsk = kept.token == null
                kept.askAgain(sharing.line.behind)
            }

            ConnectionState.APART, ConnectionState.TOGETHER, ConnectionState.REFUSED -> {
                return false
            }
        }
        isNew = true
        return true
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
        return names[account] ?: if (account in party) "Party member" else "Somebody"
    }

    fun agree() {
        kept?.allow(Dates.now())
        isNew = true
    }

    fun stop() {
        Modules.set(id, false)
    }

    /** What "Delete all" leaves on this PC. */
    fun rest() = kept?.rest().orEmpty()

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
                Chats.tell("§aAll is deleted on the server and on this PC. §7Sharing is off")
                kept.rest().forEach { Chats.tell("§7Still on this PC: §f$it") }
                stop()
            }
        }) {
            it.delete()
            kept.forget()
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
            answered({ ask(OwnData(server, token)) }) { isDone, said -> game.execute { done(isDone, said) } }
        }
    }

    private companion object {
        const val PARTY = "party"
        val WITH = Kind.Choice(listOf("nobody", PARTY))
    }
}
