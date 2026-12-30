package dev.omega24.geode.test.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LevelRenderer.class)
public interface SectionsAccessor {
    @Invoker("compileSections")
    void geode$compile(CameraRenderState camera);
}
