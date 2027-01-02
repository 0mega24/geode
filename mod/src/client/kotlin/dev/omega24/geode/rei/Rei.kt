package dev.omega24.geode.rei

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.loader.ReiBusy
import me.shedaniel.rei.RoughlyEnoughItemsCoreClient
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry
import me.shedaniel.rei.impl.client.REIRuntimeImpl
import me.shedaniel.rei.plugin.client.runtime.PluginStageExecutionWatcher

object Rei {
    fun reload() = RoughlyEnoughItemsCoreClient.reloadPlugins(null, null)

    /**
     * Once in each world, as soon as nothing loads: REI starts when the server sends its recipes, and Hypixel sends
     * none; and a change of the server ends a reload halfway.
     */
    fun reloadInNewWorlds(scope: Scope) {
        var isSeen = true
        GameEvents.world.listen(scope) { isSeen = false }
        GameEvents.tick.listen(scope) {
            if (isSeen || it.level == null || ReiBusy.isReloading()) return@listen
            isSeen = true
            if (EntryRegistry.getInstance().size() == 0 || isHalfLoaded()) reload()
        }
    }

    /** What the notice over the list goes by. */
    private fun isHalfLoaded() = REIRuntimeImpl
        .getInstance()
        .hintProviders
        .any { it is PluginStageExecutionWatcher && it.notVisited().isNotEmpty() }
}
