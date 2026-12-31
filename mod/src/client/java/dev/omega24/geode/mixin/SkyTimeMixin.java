package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.ClientClockManager;
import net.minecraft.world.clock.ClockManager;
import net.minecraft.world.timeline.AttributeTrackSampler;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The sky, fog and light follow the clock through this. After TimeChanger of NoammAddons (GPL-3.0).
 */
@Mixin(AttributeTrackSampler.class)
abstract class SkyTimeMixin {
    @Shadow @Final private ClockManager clockManager;

    @ModifyExpressionValue(
            method = "applyTimeBased",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/world/clock/ClockInstance;totalTicks()J"))
    private long geode$time(long ticks) {
        long shown =
                this.clockManager instanceof ClientClockManager
                        ? HotReloader.mixinCalls.skyTime()
                        : -1;
        return shown < 0 ? ticks : shown;
    }
}
