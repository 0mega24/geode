package dev.omega24.geode.mixin;

import dev.omega24.geode.game.Bodies;
import dev.omega24.geode.game.Look;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
abstract class EntityRendererMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void geode$mark(Entity entity, EntityRenderState state, float partialTicks, CallbackInfo info) {
        int color = Look.INSTANCE.glows(entity);
        if (color != 0) {
            state.outlineColor = color;
        }
        Bodies.INSTANCE.extract(entity, state);
    }
}
