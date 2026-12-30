package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import dev.omega24.geode.engine.Boot;

import net.minecraft.client.renderer.SubmitNodeCollection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SubmitNodeCollection.class)
abstract class NameTagMixin {
    @ModifyExpressionValue(
            method = "submitNameTag",
            at = {
                @At(value = "CONSTANT", args = "floatValue=0.025"),
                @At(value = "CONSTANT", args = "floatValue=-0.025")
            })
    private float geode$size(float size) {
        return size * Boot.ports.nameSize();
    }
}
