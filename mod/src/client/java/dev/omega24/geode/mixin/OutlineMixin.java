package dev.omega24.geode.mixin;

import dev.omega24.geode.engine.Boot;
import dev.omega24.geode.engine.Ports;

import net.minecraft.client.renderer.LevelRenderer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(LevelRenderer.class)
abstract class OutlineMixin {
    private static final String LINE =
            "Lnet/minecraft/client/renderer/LevelRenderer;submitHitOutline(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/rendertype/RenderType;Lnet/minecraft/client/renderer/state/level/BlockOutlineRenderState;IFZ)V";

    @ModifyArg(
            method = "submitBlockOutline",
            at = @At(value = "INVOKE", target = LINE, ordinal = 1),
            index = 4)
    private int geode$color(int color) {
        Ports.Outline outline = Boot.ports.outline();
        return outline == null ? color : outline.color();
    }

    @ModifyArg(
            method = "submitBlockOutline",
            at = @At(value = "INVOKE", target = LINE, ordinal = 1),
            index = 5)
    private float geode$width(float width) {
        Ports.Outline outline = Boot.ports.outline();
        return outline == null ? width : outline.width();
    }
}
