package dev.omega24.geode.loader;

import me.shedaniel.rei.impl.common.plugins.ReloadManagerImpl;

/** Named only when REI is there. */
public final class ReiBusy {
    private ReiBusy() {}

    /** By the work that runs: what its plugins say of themselves stays when a fault ends a reload. */
    public static boolean isReloading() {
        return ReloadManagerImpl.countRunningReloadTasks() > 0;
    }
}
