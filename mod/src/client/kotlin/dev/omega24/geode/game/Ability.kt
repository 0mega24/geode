package dev.omega24.geode.game

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.HypixelValues
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack

/**
 * How long you have to wait for each ability. What it costs over the hotbar says that you used one, the item says how
 * long it takes. For the pickaxe ability the chat says it, and the tab list has the seconds too, a bit late, and puts
 * right what the tool does not know.
 */
object Ability {
    /** The pickaxe ability. */
    var name = ""
        private set

    /** [isSure] when the chat told of it; then the chat also tells when it is over. */
    private class Wait(val readyAt: Long, val whole: Long, val isSure: Boolean = false)

    private val waits = HashMap<String, Wait>()
    private var lastUse = ""

    private val ON_TOOL by HypixelValues.pattern("abilities.on_tool")
    private val WAIT by HypixelValues.pattern("abilities.cooldown")
    private val COST by HypixelValues.pattern("abilities.mana_cost")
    private val MANA by HypixelValues.pattern("abilities.mana")
    private val USED by HypixelValues.pattern("abilities.used")
    private val READY by HypixelValues.pattern("abilities.ready")
    private val TAB by HypixelValues.pattern("abilities.in_tab_list")

    /** What the tab list may be behind or ahead, in seconds. */
    private const val SLACK = 4

    /** For a tool that does not tell; the tab list puts it right. */
    private const val UNKNOWN = 60_000L

    fun seconds(now: Long, of: String = name) =
        (((waits[of]?.readyAt ?: 0) - now + 999) / 1000).coerceAtLeast(0).toInt()

    /** 1 right after you used it, 0 when it is ready. */
    fun share(now: Long, of: String = name) =
        waits[of]?.let { ((it.readyAt - now).toFloat() / it.whole).coerceIn(0f, 1f) } ?: 0f

    /** The name of the ability that this item has; empty for none. */
    fun on(stack: ItemStack) = stack.lore
        .firstNotNullOfOrNull { ON_TOOL.find(it) }
        ?.groupValues
        ?.get(1)
        .orEmpty()

    /** The mana that a right click with a tool of this [lore] takes; null when it takes none. */
    fun cost(lore: List<String>) = lore
        .dropWhile { !ON_TOOL.containsMatchIn(it) }
        .drop(1)
        .takeWhile { !it.startsWith("Ability: ") }
        .firstNotNullOfOrNull { COST.find(it) }
        ?.let { number(it.groupValues[1]).toInt() }

    internal fun start(scope: Scope) =
        with(scope) {
            Chats.heard.listen { message ->
                val tool = Minecraft.getInstance().player?.mainHandItem
                heard(message.plain.trim(), tool?.lore.orEmpty(), Dates.now())
            }
            ScreenTextReader.actionBarChanged.listen { bar ->
                val tool = Minecraft.getInstance().player?.mainHandItem
                used(bar.manaUse?.text.orEmpty(), tool?.lore.orEmpty(), Dates.now())
            }
            ScreenTextReader.tabRead.listen { tab ->
                val line = tab.section("Pickaxe Ability")?.lines?.firstOrNull() ?: return@listen
                tab(line.replace(CODE, ""), Dates.now())
            }
        }

    fun heard(line: String, tool: List<String>, now: Long) {
        USED.find(line)?.let {
            name = it.groupValues[1]
            waits[name] = (wait(tool, name) ?: waits[name]?.whole ?: UNKNOWN).let { Wait(now + it, it, isSure = true) }
        }
        READY.find(line)?.let { waits.remove(it.groupValues[1]) }
    }

    /** [line] is such as `-49 Mana (Speed Boost)`. It stays for a while, and that is one use. */
    fun used(line: String, tool: List<String>, now: Long) {
        if (line == lastUse) return
        lastUse = line
        val ability = MANA.find(line)?.groupValues?.get(1) ?: return
        // Each block costs mana while a pickaxe ability is on.
        if (ability == name || seconds(now, ability) > 0) return
        begin(ability, wait(tool, ability) ?: return, now)
    }

    /** An item may have more than one; the time stands below the name of each. */
    private fun wait(tool: List<String>, ability: String) = tool
        .dropWhile { !it.startsWith("Ability: $ability") }
        .drop(1)
        .takeWhile { !it.startsWith("Ability: ") }
        .firstNotNullOfOrNull { WAIT.find(it) }
        ?.let { number(it.groupValues[1]) * 1000 }
        ?.toLong()

    fun tab(line: String, now: Long) {
        val (ability, left) = TAB.find(line)?.destructured ?: return
        name = ability
        val seconds = left.toIntOrNull() ?: 0
        // Right after a use the list still says `Available`.
        if (seconds == 0 && waits[ability]?.isSure == true && seconds(now) > 0) return
        if (kotlin.math.abs(seconds - seconds(now)) <= SLACK) return
        // More than before is a new wait, which the bar should show in full.
        val whole = waits[name]?.whole?.takeIf { seconds <= seconds(now) } ?: (seconds * 1000L)
        waits[name] = Wait(now + seconds * 1000L, whole)
    }

    private fun begin(ability: String, length: Long, now: Long) {
        waits[ability] = Wait(now + length, length)
    }

    private fun number(text: String) = text.replace(",", "").toDouble()

    private val CODE = Regex("§.")
}
