package dev.omega24.geode.loader;

import me.shedaniel.rei.impl.common.plugins.ReloadManagerImpl;

/** Named only when REI is there. */
public final class ReiBusy {
    private ReiBusy() {}

    /** By the work that runs: the flag of REI is off between two steps, and stays after a fault. */
    public static boolean isReloading() {
        return ReloadManagerImpl.countRunningReloadTasks() > 0;
    }
}
