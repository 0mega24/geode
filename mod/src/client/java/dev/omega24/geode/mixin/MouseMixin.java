package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.omega24.geode.game.Look;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While zoomed in, the wheel changes the zoom and the view turns slower by as much. */
@Mixin(MouseHandler.class)
abstract class MouseMixin {
    @Shadow @Final private Minecraft minecraft;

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
