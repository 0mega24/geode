package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.omega24.geode.game.Look;
import dev.omega24.geode.game.Press;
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

/** Clicks count as a press. While zoomed in, the wheel changes the zoom and the view turns slower by as much. */
@Mixin(MouseHandler.class)
abstract class MouseMixin {
    @Shadow @Final private Minecraft minecraft;

    @WrapMethod(method = "onButton")
    private void geode$press(long handle, MouseButtonInfo button, int action, Operation<Void> vanilla) {
        if (action != 1) {
            vanilla.call(handle, button, action);
            return;
        }
        Press.INSTANCE.begin();
        try {
            vanilla.call(handle, button, action);
        } finally {
            Press.INSTANCE.end();
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void geode$wheel(long handle, double x, double y, CallbackInfo info) {
        if (this.minecraft.gui.screen() == null && Look.INSTANCE.getWheel().invoke(y)) {
            info.cancel();
        }
    }

    @WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void geode$turn(LocalPlayer player, double x, double y, Operation<Void> turn) {
        float zoom = Look.INSTANCE.getZoom().invoke();
        turn.call(player, x / zoom, y / zoom);
    }
}
