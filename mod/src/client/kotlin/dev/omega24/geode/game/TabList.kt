package dev.omega24.geode.game

import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues

/**
 * The tab list as Hypixel fills it: first the players, then blocks with a heading and indented lines.
 * All text keeps its `§` colours.
 */
class TabList private constructor(val groups: List<Group>, val sections: List<Section>) {
    /** Such as `Players`, `Coop` or `Guests`. */
    class Group(val title: String, val count: Int, val players: List<TabListPlayer>)

    data class TabListPlayer(val name: String, val level: String, val note: String)

    /** [value] is what stands behind the heading on the same line, such as `19/19` for minions. */
    data class Section(val title: String, val value: String, val lines: List<String>)

    data class Commission(val name: String, val percent: Float)

    fun section(title: String) = sections.firstOrNull { it.title == title }

    /** Lines about the island itself, such as the weather. */
    val info get() = (section("Area") ?: section("Dungeon"))?.lines.orEmpty()

    fun info(name: String) =
        info
            .map(::split)
            .firstOrNull { it.first.plain.trim() == name }
            ?.second
            ?.plain
            .orEmpty()

    val commissions get() =
        section("Commissions")?.lines.orEmpty().mapNotNull { line ->
            COMMISSION.find(line.plain)?.let {
                Commission(it.groupValues[1], it.groupValues[2].toFloatOrNull() ?: 100f)
            }
        }

    /** The levels that it shows; it stops at the cap. */
    val skills by lazy {
        section("Skills")?.lines.orEmpty().mapNotNull { line ->
            val (name, level) = SKILL.find(line.plain)?.destructured ?: return@mapNotNull null
            level.toIntOrNull()?.let { name to it }
        }
    }

    fun skillLevel(name: String) = skills.firstOrNull { it.first == name }?.second

    /** Such as `19/24`; empty when the list does not say it. */
    fun lobby(island: String): String {
        val now = groups.firstOrNull { it.title == "Players" }?.count ?: return ""
        val size = if (info("Server").startsWith("mega")) 60 else sizes[island] ?: 24
        return if (island in OWN) "$now" else "$now/$size"
    }

    companion object {
        val EMPTY = TabList(emptyList(), emptyList())

        private val GROUP by HypixelValues.pattern("tab_list.group")
        private val PLAYER by HypixelValues.pattern("tab_list.player")
        private val AWAY by HypixelValues.pattern("tab_list.away")
        private val COMMISSION by HypixelValues.pattern("tab_list.commission")
        private val SKILL by HypixelValues.pattern("tab_list.skill")
        private val COLON = Regex(""":(?=(?:§.)*(?: |$))""")
        private val CODES = Regex("§.")
        private val OWN = setOf("Private Island", "Garden")

        /** Lobby sizes that differ from the usual 24. */
        private val sizes =
            mapOf(
                "Hub" to 26,
                "Dwarven Mines" to 26,
                "The End" to 28,
                "Jerry's Workshop" to 27,
                "Backwater Bayou" to 16,
                "Lotus Atoll" to 16,
                "Moonglade Marsh" to 12,
                "Dark Auction" to 12,
                "Catacombs" to 5,
                "Kuudra" to 4,
                "Mineshaft" to 4,
                "Critter Safari" to 4,
            )

        /** Cuts `Key: value` in two. The value keeps the colour that was running. */
        fun split(line: String): Pair<String, String> {
            val colon = COLON.find(line) ?: return line.trim() to ""
            val left = line.substring(0, colon.range.first)
            val color = CODES
                .findAll(left)
                .lastOrNull { it.value != "§l" }
                ?.value
                .orEmpty()
            val right = line.substring(colon.range.last + 1).trim()
            return left.trim() to if (right.isEmpty() || right.startsWith("§")) right else color + right
        }

        fun read(tab: List<String>): TabList {
            val groups = LinkedHashMap<String, Group>()
            val sections = mutableListOf<Section>()
            var players: MutableList<TabListPlayer>? = null
            var lines: MutableList<String>? = null
            var inside = false
            for (line in tab) {
                val plain = line.plain
                val title = plain.trim()
                if (title == "Info" || title.isEmpty()) {
                    inside = inside || title == "Info"
                    lines = null
                    continue
                }
                inside = inside || title.startsWith("Area:") || title.startsWith("Dungeon:")
                if (inside) {
                    if (plain.startsWith(" ")) {
                        lines?.add(line)
                    } else {
                        lines = mutableListOf()
                        val (name, value) = split(line)
                        sections += Section(name.plain, value, lines)
                    }
                    continue
                }
                val group = GROUP.find(plain)
                if (group != null) {
                    // A long list has the same heading again on top of its next column.
                    val name = group.groupValues[1]
                    val old = groups[name]
                    players = old?.players as MutableList<TabListPlayer>? ?: mutableListOf()
                    groups[name] = Group(name, group.groupValues[2].toInt(), players)
                    continue
                }
                val player =
                    PLAYER.find(line)?.let { TabListPlayer(it.groupValues[2], it.groupValues[1], "") }
                        ?: AWAY.find(plain)?.let {
                            TabListPlayer(it.groupValues[1], "", it.groupValues[2].removePrefix("Offline "))
                        }
                if (player != null) players?.add(player)
            }
            return TabList(groups.values.toList(), sections)
        }
    }
}
