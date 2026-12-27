package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack

/**
 * The pickaxe ability and how long you have to wait for it. The chat says when you use it and the tool says how long
 * it takes; the tab list has the seconds too, a bit late, and puts right what the tool does not know.
 */
object Ability {
    var name = ""
        private set
    private var readyAt = 0L
    private var whole = 1L

    private val ON_TOOL = Regex("""^Ability: (.+?) +RIGHT CLICK$""")
    private val WAIT = Regex("""^Cooldown: ([\d,]+)s$""")
    private val USED = Regex("""^You used your (.+) Pickaxe Ability!$""")
    private val READY = Regex("""^(.+) is now available!$""")
    private val TAB = Regex("""^ *(.+): (?:(\d+)s|Available)$""")

    /** What the tab list may be behind or ahead, in seconds. */
    private const val SLACK = 4

    fun seconds(now: Long) = ((readyAt - now + 999) / 1000).coerceAtLeast(0).toInt()

    /** 1 right after you used it, 0 when it is ready. */
    fun share(now: Long) = ((readyAt - now).toFloat() / whole).coerceIn(0f, 1f)

    /** The name of the ability that this item has; empty for none. */
    fun on(stack: ItemStack) = stack.lore
        .firstNotNullOfOrNull { ON_TOOL.find(it) }
        ?.groupValues
        ?.get(1)
        .orEmpty()

    internal fun start(scope: Scope) =
        with(scope) {
            Chats.heard.listen { message ->
                val tool = Minecraft.getInstance().player?.mainHandItem
                heard(message.plain.trim(), tool?.lore.orEmpty(), System.currentTimeMillis())
            }
            Stats.tabRead.listen { tab ->
                val line = tab.section("Pickaxe Ability")?.lines?.firstOrNull() ?: return@listen
                tab(line.replace(CODE, ""), System.currentTimeMillis())
            }
        }

    fun heard(line: String, tool: List<String>, now: Long) {
        USED.find(line)?.let {
            name = it.groupValues[1]
            val wait = tool.firstNotNullOfOrNull { text -> WAIT.find(text) }?.groupValues?.get(1) ?: return
            begin(wait.replace(",", "").toInt(), now)
        }
        READY.find(line)?.let { if (it.groupValues[1] == name) readyAt = 0 }
    }

    fun tab(line: String, now: Long) {
        val (ability, left) = TAB.find(line)?.destructured ?: return
        name = ability
        val seconds = left.toIntOrNull() ?: 0
        if (kotlin.math.abs(seconds - seconds(now)) <= SLACK) return
        // More than before is a new wait, which the bar should show in full.
        if (seconds > seconds(now)) begin(seconds, now) else readyAt = now + seconds * 1000L
    }

    private fun begin(seconds: Int, now: Long) {
        whole = seconds * 1000L
        readyAt = now + whole
    }

    private val CODE = Regex("§.")
}
