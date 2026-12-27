package dev.omega24.geode.module.recipes

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.SkyItems
import net.fabricmc.loader.api.FabricLoader

/** SkyBlock items, recipes and uses in REI. Off, REI shows vanilla again. */
class Main : Module() {
    override val page = Page.ITEMS
    override val title = "Recipes"
    override val help = "SkyBlock items in REI: R for the recipe, U for its uses"

    override fun Scope.start() {
        if (FabricLoader.getInstance().isModLoaded("roughlyenoughitems")) SkyItems.open(this)
    }
}
