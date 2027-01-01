package dev.omega24.geode.module.editor

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Menus
import dev.omega24.geode.ui.EditorKeys
import dev.omega24.geode.ui.PartMenu

/** What helps you in the Move HUD screen. Each has a key there, and what you switch with that is kept. */
class Main : Module() {
    override val title = "Helpers of the HUD editor"

    override fun Scope.start() {
        helpers()
        switch("menu", "A right click on a part while a menu or the chat is open", false) { PartMenu.isOn = it }
            .also { PartMenu.isOn = it.value }
        onStop { PartMenu.isOn = false }
        val over by setting("over", "Move HUD over an open menu", "", Kind.Key)
        Menus.key.listen {
            if (it.key != over) return@listen
            it.isUsed = true
            PartMenu.edit()
        }
    }

    private fun Scope.helpers() = EditorKeys.own(
        this,
        mapOf(
            EditorKeys.LINES to switch("snap", "A part goes to lines that are near", true),
            EditorKeys.GRID to switch("grid", "A grid that parts go to", false),
            EditorKeys.BLUR to switch("blur", "The world is blurred", false),
            EditorKeys.SAMPLES to switch("samples", "Empty parts show made-up values", false),
            EditorKeys.GROUND to setting("ground", "Behind the HUD", EditorKeys.WORLD, Kind.Choice(EditorKeys.GROUNDS)),
            EditorKeys.LIST to switch("keys", "The keys stand on the screen", true),
        ),
    )
}
