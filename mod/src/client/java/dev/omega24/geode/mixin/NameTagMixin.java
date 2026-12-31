package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.renderer.SubmitNodeCollection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(SubmitNodeCollection.class)
abstract class NameTagMixin {
    @ModifyExpressionValue(
            method = "submitNameTag",
            at = {
                @At(value = "CONSTANT", args = "floatValue=0.025"),
                @At(value = "CONSTANT", args = "floatValue=-0.025")
            })
    private float geode$size(float size) {
        return size * HotReloader.mixinCalls.nameSize();
    }

    /**
     * A line hangs down from its place, so a larger one is lifted by what it grows, or it would
     * grow into the head.
     */
    @ModifyArg(
            method = "submitNameTag",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(DDD)V"),
            index = 1)
    private double geode$lift(double y) {
        return y + 9 * 0.025 * (HotReloader.mixinCalls.nameSize() - 1);
    }
}
