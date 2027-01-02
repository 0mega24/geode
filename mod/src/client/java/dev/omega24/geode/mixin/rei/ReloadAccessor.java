package dev.omega24.geode.mixin.rei;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.concurrent.Future;

/** One task that reloads REI. */
@Mixin(
        targets = "me.shedaniel.rei.impl.common.plugins.ReloadManagerImpl$Task",
        remap = false)
public interface ReloadAccessor {
    @Accessor("future")
    Future<?> geode$future();
}
