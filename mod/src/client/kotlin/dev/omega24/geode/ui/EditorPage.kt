package dev.omega24.geode.ui

import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Zone

/** What the Move HUD screen shows of a part. One with a [parent] opens from there, and Back leads to it. */
enum class EditorPage(val title: String, val parent: EditorPage? = null) {
    SETTINGS("Settings"),
    STYLE("Style"),
    PLACE("Place"),
    SHOWS("When"),
    EXACT("Exact", PLACE),
    COPY("Copy to", PLACE),
    ISLANDS("Choose", SHOWS),
    ;

    val tab get() = parent ?: this

    companion object {
        /** The tabs that [part] has. */
        fun of(part: HudPart, hasSettings: Boolean) = listOfNotNull(
            SETTINGS.takeIf { hasSettings },
            STYLE.takeIf { part.layout.style.isNotEmpty() },
            PLACE,
            SHOWS.takeIf { part.zone != Zone.STRIP },
        )
    }
}
