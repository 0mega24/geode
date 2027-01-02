package dev.omega24.geode.mixin.rei;

import me.shedaniel.rei.impl.common.plugins.ReloadManagerImpl;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** The tasks that reload REI; one that ends at once is never taken out. */
@Mixin(value = ReloadManagerImpl.class, remap = false)
public interface ReloadsAccessor {
    @Accessor("RELOAD_TASKS")
    static List<?> geode$tasks() {
        throw new AssertionError();
    }
}
