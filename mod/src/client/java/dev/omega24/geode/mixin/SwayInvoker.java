package dev.omega24.geode.mixin;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * How the world sways while you walk and when you are hit, so that marks on the HUD stay on their
 * places.
 */
@Mixin(GameRenderer.class)
public interface SwayInvoker {
    @Invoker("bobView")
    void geode$walk(CameraRenderState camera, PoseStack pose);

    @Invoker("bobHurt")
    void geode$hurt(CameraRenderState camera, PoseStack pose);
}
