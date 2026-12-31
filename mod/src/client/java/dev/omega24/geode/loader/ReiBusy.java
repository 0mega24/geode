package dev.omega24.geode.loader;

import me.shedaniel.rei.api.common.plugins.PluginManager;

/** Named only when REI is there. */
final class ReiBusy {
    private ReiBusy() {}

    static boolean isReloading() {
        return PluginManager.areAnyReloading();
    }
}
