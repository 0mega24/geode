package dev.omega24.geode.module.boss

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/**
 * Your slayer boss, from the texts that float over it: name and health, then a timer, then whose it is, each the next
 * entity. After SlayerManager and SlayerBossBar of Skyblocker (LGPL-3.0).
 */
class Slayer {
    class Fight(val name: String, val share: Float, val note: String)

    private var most = 0.0
    private var boss = 0
    var now: Fight? = null
        private set
    var text: Component = Component.empty()
        private set

    fun look() {
        val game = Minecraft.getInstance()
        val me = "Spawned by: ${game.user.name}"
        val owner = Mobs.stands.firstOrNull { it.second.replace(CODE, "") == me }?.first
        val title = owner
            ?.level()
            ?.getEntity(owner.id - 2)
            ?.customName
            ?.plain
        if (owner == null || title == null) {
            now = null
            boss = 0
            return
        }
        if (boss != owner.id) most = 0.0
        boss = owner.id
        val timer = owner
            .level()
            .getEntity(owner.id - 1)
            ?.customName
            ?.plain
            .orEmpty()
        val (left, whole) = health(title) ?: (0.0 to 0.0)
        // Without a second number the most that was seen is the whole.
        most = maxOf(most, whole, left)
        val time = TIMER.find(timer)?.value.orEmpty()
        val fight = Fight(name(title), if (most > 0) (left / most).toFloat() else 1f, time)
        now = fight
        text = Theme.paint("§c${fight.name} §f${amount(title)} §7$time")
    }

    companion object {
        private val CODE = Regex("§.")
        private val TIMER = Regex("""\d+:\d\d""")
        private val HEALTH by HypixelValues.pattern("mobs.health")
        private val HITS by HypixelValues.pattern("mobs.hits")

        /** What is left and the whole; 0 for the whole when the text does not say it. */
        fun health(text: String): Pair<Double, Double>? {
            HITS.find(text)?.let { return number(it.groupValues[1]) to 0.0 }
            val (left, whole) = HEALTH.find(text)?.destructured ?: return null
            return number(left) to if (whole.isEmpty()) 0.0 else number(whole)
        }

        /** As the game writes it. */
        fun amount(text: String) = HITS.find(text)?.value ?: HEALTH.find(text)?.value.orEmpty()

        fun name(text: String) = text.replace(HITS, "").replace(HEALTH, "").trim(' ', '☠', '✯')

        private fun number(text: String): Double {
            val by = when (text.last()) {
                'k' -> 1e3
                'M' -> 1e6
                'B' -> 1e9
                else -> 1.0
            }
            return (text.trimEnd('k', 'M', 'B').replace(",", "").toDoubleOrNull() ?: 0.0) * by
        }
    }
}
