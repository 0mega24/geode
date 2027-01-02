package dev.omega24.geode.game

import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.core.plain
import dev.omega24.geode.loader.SwappableListener
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/** Reads the sidebar lines and the action bar into values, and logs what it does not know. */
object ScreenTextReader {
    val actionBarChanged = Signal<ActionBar>()
    val sidebarRead = Signal<List<SidebarLine>>()

    var sidebar = emptyList<SidebarLine>()
        private set

    /** Your coins as the sidebar last had them: while you gather, Hypixel puts powder or whispers in their place. */
    var purse: String? = null
        private set

    /** The same for your bits. */
    var bits: String? = null
        private set

    /** The tab list in its parts, read again each time it changes. */
    var tab = TabList.EMPTY
        private set
    val tabRead = Signal<TabList>()

    /** How many modules show health, defense, mana and skill XP themselves. */
    private var barOwners = 0
    private lateinit var unknown: UnknownLines
    private lateinit var privacy: Privacy

    fun ownBars(scope: Scope) {
        barOwners++
        scope.onStop { barOwners-- }
    }

    /** Of the code that runs, with its commit. New code can come after the game knew the version of the mod. */
    val version: String by lazy {
        ScreenTextReader::class.java.getResourceAsStream("/geode-build")!!.use {
            it
                .readBytes()
                .decodeToString()
                .lines()
                .first()
        }
    }

    fun start(scope: Scope) {
        privacy = Privacy(Minecraft.getInstance().user.name)
        unknown = UnknownLines(dataDir.resolve("unknown.json"), version, privacy)
        Commands.add("unknown", "unknown Hypixel lines") { unknown.report() }
        with(scope) {
            Boards.tabChanged.listen { lines ->
                tab = TabList.read(lines.map { it.coded })
                tabRead.send(tab)
                Minecraft
                    .getInstance()
                    .player
                    ?.connection
                    ?.onlinePlayers
                    ?.forEach { privacy.online(it.profile.name()) }
            }
            Boards.sidebarChanged.listen { lines ->
                lines.forEach { privacy.learn(it.plain) }
                sidebar = SidebarLine.read(lines.map { it.coded })
                purse = value(SidebarLine.SidebarLineKind.PURSE) ?: purse
                bits = value(SidebarLine.SidebarLineKind.BITS) ?: bits
                sidebarRead.send(sidebar)
            }
            // The place is known only after the sidebar was read, and outside SkyBlock all lines are strange.
            Boards.settled.listen { place ->
                if (place.inSkyBlock) {
                    sidebar
                        .filter {
                            it.kind == SidebarLine.SidebarLineKind.UNKNOWN
                        }.forEach { unknown.add("sidebar", it.text.plain, place.area) }
                }
            }
            var ticks = 0
            GameEvents.tick.listen { if (++ticks % SAVE_TICKS == 0) save() }
            GameEvents.world.listen { save() }
        }
        SwappableListener.of(ClientReceiveMessageEvents.MODIFY_GAME).register { message, overlay ->
            if (overlay) painted(actionBar(message)) else message
        }
        SwappableListener.of(ClientReceiveMessageEvents.GAME_CANCELED).register { message, overlay ->
            if (overlay) hidden(message)
        }
    }

    private fun painted(line: Component) = paint?.takeIf { Boards.place.inSkyBlock }?.invoke(line) ?: line

    private fun value(kind: SidebarLine.SidebarLineKind) = sidebar.firstOrNull { it.kind == kind }?.value

    /** The server sends it again only when it changes. */
    var last: Component? = null

    /** Whether a part of the HUD shows your true defense, so the line above the hotbar does not. */
    var ownsTrueDefense = false

    /** The same for the secrets of a dungeon room. */
    var ownsSecrets = false

    /** Another look for what is left above the hotbar. */
    var paint: ((Component) -> Component)? = null

    /** What the vanilla line shows of it. */
    var left: Component? = null
        private set

    internal fun again(message: Component) {
        actionBar(message)
    }

    fun save() = unknown.save()

    /** [line] of the sidebar with what a new pattern needs, and without the names of people. */
    fun report(line: String) = Boards.place.run { "Sidebar, $island, $area, Geode $version: ${privacy.hide(line)}" }

    /** Another mod took the line away for bars of its own. */
    private fun hidden(message: Component) {
        actionBar(message)
        left = null
    }

    /** Returns what is left for the vanilla line. */
    private fun actionBar(message: Component): Component {
        if (!Boards.place.inSkyBlock) return message.also { left = it }
        last = message
        val bar = ActionBar.read(message.coded)
        bar.rest.forEach { unknown.add("action bar", it.plain, Boards.place.area) }
        actionBarChanged.send(bar)
        val known = bar.health != null || bar.defense != null || bar.mana != null || bar.skill != null ||
            bar.riftTime != null
        if (barOwners == 0 || !known) return message.also { left = it }
        return Component.literal((bar.notes.filterNot(::isOwned) + bar.rest).joinToString("     ")).also { left = it }
    }

    private fun isOwned(note: String): Boolean {
        val plain = note.plain
        return (ownsTrueDefense && ActionBar.TRUE_DEFENSE in plain) || (ownsSecrets && ActionBar.SECRETS in plain)
    }

    private const val SAVE_TICKS = 20 * 60
}
