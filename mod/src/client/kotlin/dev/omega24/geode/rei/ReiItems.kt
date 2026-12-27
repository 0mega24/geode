package dev.omega24.geode.rei

import dev.omega24.geode.data.SkyItems
import me.shedaniel.rei.api.common.entry.comparison.ItemComparatorRegistry
import me.shedaniel.rei.api.common.plugins.REICommonPlugin

/** REI looks only at the vanilla enchantments of a book, so all SkyBlock books would be one item. */
class ReiItems : REICommonPlugin {
    override fun registerItemComparators(registry: ItemComparatorRegistry) =
        registry.registerGlobal { _, stack -> SkyItems.id(stack).hashCode().toLong() }
}
