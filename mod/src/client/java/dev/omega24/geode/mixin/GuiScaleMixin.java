package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** A new window size keeps the size of the open menu. */
@Mixin(Minecraft.class)
abstract class GuiScaleMixin {
    @Shadow @Final public Gui gui;

    @ModifyExpressionValue(
            method = "resizeGui",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;"))
    private Object geode$scale(Object normal) {
        return this.gui == null
                ? normal
                : HotReloader.mixinCalls.guiScale(this.gui.screen(), (Integer) normal);
    }
}
