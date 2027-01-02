package dev.omega24.geode.game

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.mixin.BossBarsAccessor
import net.hypixel.data.type.GameType.SKYBLOCK
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.PlayerInfo
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.TextColor
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket
import net.minecraft.network.protocol.game.ClientboundResetScorePacket
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket
import net.minecraft.network.protocol.game.ClientboundSetScorePacket
import net.minecraft.world.BossEvent
import net.minecraft.world.level.GameType
import net.minecraft.world.scores.DisplaySlot
import net.minecraft.world.scores.PlayerScoreEntry
import net.minecraft.world.scores.PlayerTeam
import java.util.EnumSet
import java.util.Optional

/**
 * Where you are: the island from Hypixel itself, or from the tab list while it says nothing, and the area from the
 * sidebar. Both are empty outside SkyBlock.
 */
data class Location(val island: String = "", val area: String = "") {
    val inSkyBlock get() = island.isNotEmpty() || area.isNotEmpty()

    companion object {
        // The Rift has its own sign in front of the area.
        private val AREA by HypixelValues.pattern("sidebar.area")
        private val ISLAND by HypixelValues.pattern("tab_list.island")

        fun read(sidebar: List<String>, tab: List<String>, told: ClientboundLocationPacket? = null) =
            Location(
                island = told?.let(::islandOf)
                    ?: tab.firstNotNullOfOrNull { ISLAND.find(it)?.groupValues?.get(1) }.orEmpty(),
                area = sidebar.firstNotNullOfOrNull { AREA.find(it)?.groupValues?.get(1) }.orEmpty(),
            )

        /** By the name of the tab list, as settings and layouts are kept by it. Null when Hypixel does not say it. */
        private fun islandOf(told: ClientboundLocationPacket): String? {
            if (told.serverType.orElse(null) != SKYBLOCK) return ""
            return told.mode
                .map { Island.ofId(it)?.title }
                .or(told::getMap)
                .orElse(null)
        }
    }
}

/** Reads the sidebar and the tab list, at most once a tick and only when the server changed them. */
object Boards {
    val sidebarChanged = Signal<List<Component>>()
    val tabChanged = Signal<List<Component>>()
    val placeChanged = Signal<Location>()

    /** After an update, when the sidebar, the tab list and the place all fit together. */
    val settled = Signal<Location>()

    /** The title is the first line. */
    var sidebar = emptyList<Component>()
        private set
    var tab = emptyList<Component>()
        private set
    var place = Location()
        private set

    /** What Hypixel said of this world. It says it once, so new code gets it from the old. */
    var told: ClientboundLocationPacket? = null
        private set

    /** The name of the lobby, such as `mini123AB`; empty when nobody says it. */
    val lobby get() = told?.serverName ?: ScreenTextReader.tab.info("Server")

    private val SKYBLOCK by HypixelValues.pattern("sidebar.title")
    private val LOBBY by HypixelValues.pattern("sidebar.lobby_title")
    private val BRAND by HypixelValues.pattern("sidebar.brand")

    /** When this world came, in milliseconds. */
    private var since = Dates.now()

    /**
     * For what must not be lost: also true from the start of a world until its sidebar shows that this is not SkyBlock.
     * A server that shows no sidebar at all counts as another one after a while.
     */
    val mayBeSkyBlock
        get() = place.inSkyBlock || when (val title = sidebar.firstOrNull()) {
            null -> Dates.now() - since < SILENT
            else -> SKYBLOCK.containsMatchIn(title.plain)
        }

    private const val SILENT = 20_000L

    /** Also in the lobby of Hypixel and between two of its servers: what is said there stands in the same chat. */
    val isChatOfSkyBlock
        get() = place.inSkyBlock || (
            isHypixel && sidebar.firstOrNull()?.plain.let {
                it == null || SKYBLOCK.containsMatchIn(it) || LOBBY.matches(it)
            }
        )

    private val isHypixel get() =
        Minecraft
            .getInstance()
            .connection
            ?.serverBrand()
            ?.let(BRAND::containsMatchIn) == true

    /** Comes for every player again and again, and the tab list shows nothing of it. */
    private val PING = EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY)

    private var sidebarDirty = false
    private var tabDirty = false

    private val scoreOrder =
        compareByDescending<PlayerScoreEntry> { it.value() }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.owner() }
    private val tabOrder =
        compareByDescending<PlayerInfo> { it.tabListOrder }
            .thenBy { it.gameMode == GameType.SPECTATOR }
            .thenBy { it.team?.name.orEmpty() }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.profile.name() }

    fun start(scope: Scope) =
        with(scope) {
            packet<ClientboundSetScorePacket> { sidebarDirty = true }
            packet<ClientboundResetScorePacket> { sidebarDirty = true }
            packet<ClientboundSetObjectivePacket> { sidebarDirty = true }
            packet<ClientboundSetDisplayObjectivePacket> { sidebarDirty = true }
            packet<ClientboundSetPlayerTeamPacket> {
                sidebarDirty = true
                if (!tabDirty && isOfPlayers(it)) tabDirty = true
            }
            packet<ClientboundPlayerInfoRemovePacket> { tabDirty = true }
            packet<ClientboundPlayerInfoUpdatePacket> { if (it.actions() != PING) tabDirty = true }
            GameEvents.world.listen {
                since = Dates.now()
                told = null
                sidebarDirty = true
                tabDirty = true
            }
            GameEvents.hypixel.listen { if (it is ClientboundLocationPacket) hear(it) }
            GameEvents.tick.listen(::update)
        }

    /** A newer version of the packet has nothing in it that we could read. */
    fun hear(packet: ClientboundLocationPacket) {
        if (!packet.isExpectedVersion) return
        told = packet
        tabDirty = true
    }

    /** The team of a player gives the name in the tab list its rank and place; most teams are lines of the sidebar. */
    private fun isOfPlayers(packet: ClientboundSetPlayerTeamPacket): Boolean {
        val connection = Minecraft.getInstance().connection ?: return false
        val names = packet.players.ifEmpty {
            // A team that is gone does not say whose it was.
            connection.scoreboard().getPlayerTeam(packet.name)?.players ?: return true
        }
        return names.any { connection.getPlayerInfo(it) != null }
    }

    private fun update(game: Minecraft) {
        if (!sidebarDirty && !tabDirty) return
        if (sidebarDirty) {
            sidebarDirty = false
            val new = readSidebar(game)
            if (new != sidebar) {
                sidebar = new
                sidebarChanged.send(new)
            }
        }
        if (tabDirty) {
            tabDirty = false
            val new = readTab(game)
            if (new != tab) {
                tab = new
                tabChanged.send(new)
            }
        }
        val now = Location.read(sidebar.map { it.plain }, tab.map { it.plain }, told)
        if (now != place) {
            place = now
            placeChanged.send(now)
        }
        settled.send(place)
    }

    private fun readSidebar(game: Minecraft): List<Component> {
        val board = game.level?.scoreboard ?: return emptyList()
        val shown = board.getDisplayObjective(DisplaySlot.SIDEBAR) ?: return emptyList()
        return listOf(shown.displayName) +
            board
                .listPlayerScores(shown)
                .filterNot { it.isHidden }
                .sortedWith(scoreOrder)
                .take(15)
                .map { PlayerTeam.formatNameForTeam(board.getPlayersTeam(it.owner()), it.ownerName()) }
    }

    private fun readTab(game: Minecraft): List<Component> {
        val list = game.player?.connection?.listedOnlinePlayers ?: return emptyList()
        return list.sortedWith(tabOrder).take(80).map(game.gui.hud.tabList::getNameForDisplay)
    }
}

/** The text without colours, also without the old `§` codes that Hypixel still puts inside it. */
val Component.plain: String get() = string.plain

/** A picture or a head in a line is one letter for the game, which is nothing to copy. So is the sign of a loud line. */
fun String.withoutPictures() = replace("\uFFFC", "").replace("\u200C", "").trim()

/** The text with a `§` code at each change of colour, whether it came as a code or as a style. */
val Component.coded: String get() {
    val out = StringBuilder()
    var last: TextColor? = null
    visit(
        { style, text ->
            if (text.isNotBlank() && style.color != last) {
                last = style.color
                out.append('§').append(style.color?.let { code(it.value) } ?: 'r')
            }
            out.append(text)
            Optional.empty<Unit>()
        },
        Style.EMPTY,
    )
    return out.toString()
}

/** The same with all that a text can have besides its colour, also where it is only a line through spaces. */
val Component.styled: String get() {
    val out = StringBuilder()
    visit(
        { style, text ->
            out.append('§').append(style.color?.let { code(it.value) } ?: 'r')
            if (style.isBold) out.append("§l")
            if (style.isItalic) out.append("§o")
            if (style.isUnderlined) out.append("§n")
            if (style.isStrikethrough) out.append("§m")
            if (style.isObfuscated) out.append("§k")
            out.append(text)
            Optional.empty<Unit>()
        },
        Style.EMPTY,
    )
    return out.toString()
}

/** Hypixel writes some texts with `#55FF55` in place of `green`. Any other colour becomes the nearest code. */
private fun code(rgb: Int) = CODES[rgb] ?: CODES.minBy { (known, _) -> distance(known, rgb) }.value

private fun distance(one: Int, other: Int) = intArrayOf(16, 8, 0).sumOf { shift ->
    ((one shr shift and 0xFF) - (other shr shift and 0xFF)).let { it * it }
}

// By number: two equal colours of the game have other hashes when only one of them has a name.
private val CODES =
    ("0123456789abcdef").associateBy { TextColor.fromLegacyFormat(ChatFormatting.getByCode(it)!!)!!.value }

/** The boss bars on screen, in the order the game draws them. */
val Minecraft.bossEvents: List<BossEvent> get() =
    (gui.hud.bossOverlay as BossBarsAccessor).`geode$bars`().values.toList()

val Minecraft.bossBars: List<Component> get() = bossEvents.map { it.name }
