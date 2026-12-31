package dev.omega24.geode.module.theme

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme

/** The colours of everything. What you write into `theme.json` counts more than the theme that you pick here. */
class Main : Module() {
    override val page = SettingsPage.LOOK
    override val title = "Theme"
    override val help = "Your own go into config/geode/themes"

    override fun Scope.start() {
        val theme = setting("colors", "Colors", Theme.DARK, Kind.Choice(Theme.all())) { Theme.use(it) }
        val accent = setting("accent", "Accent", OF_THEME, Kind.Choice(listOf(OF_THEME) + Theme.names)) {
            Theme.accentName = it
        }
        Theme.accentName = accent.value
        Theme.use(theme.value)
        Style.start(this, settings)
        onStop {
            Theme.accentName = OF_THEME
            Theme.use(Theme.DARK)
        }
    }

    private companion object {
        const val OF_THEME = "theme"
    }
}
