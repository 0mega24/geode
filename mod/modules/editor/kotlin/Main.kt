package dev.omega24.geode.module.editor

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Menus
import dev.omega24.geode.ui.EditorKeys
import dev.omega24.geode.ui.PartMenu

/** What helps you in the Move HUD screen. Each has a key there, and what you switch with that is kept. */
class Main : Module() {
    override fun Scope.start() {
        helpers()
        switch("menu", false) { PartMenu.isOn = it }
            .also { PartMenu.isOn = it.value }
        onStop { PartMenu.isOn = false }
        val over by setting("over", "", Kind.Key)
        Menus.key.listen {
            if (it.key != over) return@listen
            it.isUsed = true
            PartMenu.edit()
        }
    }

    private fun Scope.helpers() = EditorKeys.own(
        this,
        mapOf(
            EditorKeys.LINES to switch("snap", true),
            EditorKeys.GRID to switch("grid", false),
            EditorKeys.BLUR to switch("blur", false),
            EditorKeys.SAMPLES to switch("samples", false),
            EditorKeys.GROUND to setting("ground", EditorKeys.WORLD, Kind.Choice(EditorKeys.GROUNDS)),
            EditorKeys.LIST to switch("keys", true),
        ),
    )
}
