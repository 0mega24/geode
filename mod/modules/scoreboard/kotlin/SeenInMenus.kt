package dev.omega24.geode.module.scoreboard

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.readCount
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plain

/**
 * What only a menu says, as it was when you saw it: the bits that your cookies still give, and the power of your
 * accessories. As SkyblockAPI does it (MIT, CommunityCenterAPI and MaxwellAPI).
 */
class SeenInMenus(
    private val file: ProfileFile = ProfileFile("scoreboard.json"),
    private val playing: () -> String = StorageContents::profile,
    private val changed: () -> Unit,
) {
    private var last: Pair<String, Long>? = null

    /** Each is null until it was seen. */
    val bits get() = file.json["bits"]?.asLong?.let(::grouped)
    val power get() = file.json["power"]?.asString
    val strength get() = file.json["strength"]?.asString

    fun start(scope: Scope) = with(scope) {
        Menus.filled.listen { menu ->
            if (!isOurs(menu.title)) return@listen
            menu.slots.forEach { slot -> if (!slot.isEmpty) read(menu.title, slot.hoverName.plain, slot.lore) }
        }
        Chats.heard.listen { hear(it.plain) }
        ScreenTextReader.sidebarRead.listen { ScreenTextReader.bits?.let(::readCount)?.let(::have) }
    }

    /** Your own menus have these titles; that of another player or of the auction house has others. */
    private fun isOurs(title: String) = title in BITS_IN || BAGS.matches(title) || POWERS.matches(title)

    /** Each thing has one item in its menu. */
    fun read(title: String, name: String, lore: List<String>) {
        if (name == BITS_IN[title]) find(lore, BITS)?.let(::readCount)?.let { keep("bits", "$it") }
        if (BAGS.matches(title) && name == "Accessory Bag") {
            find(lore, POWER)?.let { keep("power", it) }
            find(lore, STRENGTH)?.let { keep("strength", it) }
        }
        if (POWERS.matches(title)) {
            find(lore, TOTAL)?.let { keep("strength", it) }
            if (lore.any(SELECTED::matches)) keep("power", name)
        }
    }

    fun hear(line: String) {
        CHOSEN.find(line)?.let { keep("power", it.groupValues[1]) }
        val more = MORE.find(line)?.let { readCount(it.groupValues[1]) } ?: return
        file.json["bits"]?.asLong?.let { keep("bits", "${it + more}") }
    }

    /** Bits that come in are no longer left. Another profile has its own. */
    fun have(count: Long) {
        val before = last?.takeIf { it.first == playing() }?.second
        if (before == count) return
        last = playing() to count
        val left = file.json["bits"]?.asLong ?: return
        if (before != null && count > before) keep("bits", "${maxOf(0, left - (count - before))}")
    }

    private fun find(lore: List<String>, what: Regex) = lore.firstNotNullOfOrNull(what::find)?.groupValues?.get(1)

    private fun keep(key: String, value: String) {
        if (file.json[key]?.asString == value) return
        file.change { addProperty(key, value) }
        changed()
    }

    private companion object {
        /** The menus with the bits that are left, and the item that says it. */
        val BITS_IN = mapOf("SkyBlock Menu" to "Booster Cookie", "Booster Cookie" to "Bits", "Community Shop" to "Bits")
        val BAGS by HypixelValues.pattern("menus.bags")
        val POWERS by HypixelValues.pattern("menus.powers")
        val BITS by HypixelValues.pattern("menus.bits_left")
        val POWER by HypixelValues.pattern("menus.selected_power")
        val STRENGTH by HypixelValues.pattern("menus.accessory_power")
        val TOTAL by HypixelValues.pattern("menus.accessory_power_total")
        val SELECTED by HypixelValues.pattern("menus.power_is_selected")
        val CHOSEN by HypixelValues.pattern("chat.power_chosen")
        val MORE by HypixelValues.pattern("chat.bits_more")
    }
}
