package dev.omega24.geode.loader;

import dev.omega24.geode.mixin.rei.ReloadAccessor;
import dev.omega24.geode.mixin.rei.ReloadsAccessor;

/** Named only when REI is there. */
public final class ReiBusy {
    private ReiBusy() {}

    /**
     * By the work that runs: the flag of REI is off between two steps, and stays after a fault. A
     * task that ended before REI noted it stays in its list, where REI counts it and waits for it.
     */
    public static boolean isReloading() {
        var tasks = ReloadsAccessor.geode$tasks();
        tasks.removeIf(task -> ((ReloadAccessor) task).geode$future().isDone());
        return !tasks.isEmpty();
    }
}
