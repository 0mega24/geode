package dev.omega24.geode.loader;

import me.shedaniel.rei.api.common.entry.comparison.ItemComparatorRegistry;
import me.shedaniel.rei.api.common.plugins.REICommonPlugin;

/**
 * REI looks only at the vanilla enchantments of a book, so all SkyBlock books would be one item.
 */
public final class ReiItemsEntry implements REICommonPlugin {
    @Override
    public void registerItemComparators(ItemComparatorRegistry registry) {
        registry.registerGlobal((context, stack) -> HotReloader.mixinCalls.itemKey(stack));
    }
}
