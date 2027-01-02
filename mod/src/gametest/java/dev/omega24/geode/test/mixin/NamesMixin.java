package dev.omega24.geode.test.mixin;

import dev.omega24.geode.test.WorldTexts;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The names of a picture, before the game forgets them. And the mod EntityCulling, which is in the
 * pack: of a stand that it takes for hidden it draws only the name.
 */
@Mixin(LevelExtractor.class)
abstract class NamesMixin {
    @Inject(method = "extractEntity", at = @At("HEAD"), cancellable = true)
    private void geode$cull(
            Entity entity, float partialTicks, CallbackInfoReturnable<EntityRenderState> info) {
        if (!WorldTexts.isCulled || !(entity instanceof ArmorStand) || !entity.shouldShowName()) {
            return;
        }
        var state = new EntityRenderState();
        state.entityType = EntityTypes.INTERACTION;
        state.isInvisible = true;
        state.nameTag = entity.getDisplayName();
        state.nameTagAttachment =
                entity.getAttachments()
                        .getNullable(EntityAttachment.NAME_TAG, 0, entity.getYRot(partialTicks));
        Vec3 at = entity.getPosition(partialTicks);
        state.x = at.x;
        state.y = at.y;
        state.z = at.z;
        info.setReturnValue(state);
    }

    @Inject(method = "extractVisibleEntities", at = @At("TAIL"))
    private void geode$keep(
            Camera camera,
            Frustum frustum,
            DeltaTracker time,
            LevelRenderState picture,
            CallbackInfo info) {
        WorldTexts.names =
                picture.entityRenderStates.stream().filter(state -> state.nameTag != null).toList();
    }
}
