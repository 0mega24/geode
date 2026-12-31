package dev.omega24.geode.module.barlook

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.BarText
import dev.omega24.geode.hud.Theme

/** How the bars of health and mana fill, count and are written, and the line of the game above the hotbar. */
class Main : Module() {
    override val title = "Look of health and mana"

    override fun Scope.start() {
        choice("fill", "Bars fill", BarText.Fill.entries, { it.word }) { BarText.fill = it }
        val colors = Kind.Choice(listOf(OF_THEME) + Theme.names)
        val health = setting("health", "Color of health", OF_THEME, colors) { BarText.healthColor = it }
        BarText.healthColor = health.value
        val mana = setting("mana", "Color of mana", OF_THEME, colors) { BarText.manaColor = it }
        BarText.manaColor = mana.value
        choice("between", "Between amount and maximum", BarText.Between.entries, { it.word }) { BarText.between = it }
        val maximum = switch("maximum", "Health with its maximum", false) { BarText.hasHealthMaximum = it }
        BarText.hasHealthMaximum = maximum.value
        val smooth = switch("smooth", "Numbers count smoothly", false) { BarText.isSmooth = it }
        BarText.isSmooth = smooth.value
        val rainbow = switch("rainbow", "Rainbow text above the hotbar", false) { paint(it) }
        paint(rainbow.value)
        onStop {
            BarText.reset()
            paint(false)
        }
    }

    private fun paint(isRainbow: Boolean) {
        ScreenTextReader.paint = if (isRainbow) { line -> Theme.rainbow(line.plain) } else null
    }

    /** One of [all] by its word; the first is the start value. */
    private fun <T> Scope.choice(key: String, title: String, all: List<T>, word: (T) -> String, use: (T) -> Unit) {
        val byWord = all.associateBy(word)
        val setting = setting(key, title, word(all[0]), Kind.Choice(byWord.keys.toList())) { use(byWord.getValue(it)) }
        use(byWord.getValue(setting.value))
    }

    private companion object {
        const val OF_THEME = "theme"
    }
}
