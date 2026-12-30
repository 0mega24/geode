package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.Window;

import dev.omega24.geode.engine.Boot;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.player.LocalPlayer;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Clicks count as a press. While zoomed in, the wheel changes the zoom and the view turns slower by
 * as much.
 */
@Mixin(MouseHandler.class)
abstract class MouseMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private double xpos;
    @Shadow private double ypos;

    @WrapMethod(method = "onButton")
    private void geode$press(
            long handle, MouseButtonInfo button, int action, Operation<Void> vanilla) {
        if (action != 1) {
            vanilla.call(handle, button, action);
            Boot.ports.up(button);
            return;
        }
        Boot.ports.press(true);
        try {
            if (!Boot.ports.down(button)) {
                vanilla.call(handle, button, action);
            }
        } finally {
            Boot.ports.press(false);
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void geode$wheel(long handle, double x, double y, CallbackInfo info) {
        // Before the screen gets it: another mod may use it up there. With Shift some systems send
        // it sideways.
        if (this.minecraft.gui.screen() == null
                ? Boot.ports.wheel(y)
                : Boot.ports.tooltipWheel(y == 0 ? x : y)) {
            info.cancel();
        }
    }

    /**
     * The game puts the cursor in the middle for each new screen, also when one page of the storage
     * follows another.
     */
    @WrapOperation(
            method = "releaseMouse",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/mojang/blaze3d/platform/InputConstants;releaseMouse(Lcom/mojang/blaze3d/platform/Window;DD)V"))
    private void geode$cursor(Window window, double x, double y, Operation<Void> release) {
        double[] kept = Boot.ports.keptCursor();
        if (kept != null) {
            this.xpos = kept[0];
            this.ypos = kept[1];
        }
        release.call(window, this.xpos, this.ypos);
    }

    @WrapOperation(
            method = "turnPlayer",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void geode$turn(LocalPlayer player, double x, double y, Operation<Void> turn) {
        if (Boot.ports.turn(x, y)) {
            return;
        }
        float zoom = Boot.ports.zoom();
        turn.call(player, x / zoom, y / zoom);
    }
}
