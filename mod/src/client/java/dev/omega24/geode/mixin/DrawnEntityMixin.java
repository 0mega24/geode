package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.world.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Every entity of a picture comes by here, also one behind a wall: of those EntityCulling draws
 * only the name, and never asks their renderer.
 */
@Mixin(LevelExtractor.class)
abstract class DrawnEntityMixin {
    @ModifyExpressionValue(
            method = "extractVisibleEntities",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractEntity(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"))
    private EntityRenderState geode$name(EntityRenderState state, @Local Entity entity) {
        HotReloader.mixinCalls.nameTag(entity, state);
        return state;
    }
}
