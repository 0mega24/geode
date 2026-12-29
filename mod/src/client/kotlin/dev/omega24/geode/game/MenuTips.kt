package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import net.minecraft.client.Minecraft

/** What menus of ours ask about tooltips. The module of the tooltips has the settings; without it nothing changes. */
object MenuTips {
    private val IS_SHIFT = { Minecraft.getInstance().hasShiftDown() }

    /** Whether an item in a picture of a whole set shows its tooltip now. */
    var hasSet: () -> Boolean = IS_SHIFT
        private set

    /** Whether a card beside the menu tells where you have more of the item under the mouse. */
    var hasWhere: () -> Boolean = { true }
        private set

    fun own(scope: Scope, hasSet: () -> Boolean, hasWhere: () -> Boolean) {
        this.hasSet = hasSet
        this.hasWhere = hasWhere
        scope.onStop {
            this.hasSet = IS_SHIFT
            this.hasWhere = { true }
        }
    }
}
