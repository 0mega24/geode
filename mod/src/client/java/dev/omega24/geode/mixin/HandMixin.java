package dev.omega24.geode.mixin;

import com.mojang.blaze3d.vertex.PoseStack;

import dev.omega24.geode.loader.HotReloader;
import dev.omega24.geode.loader.MixinCalls;

import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After Viewmodel of NoFrills (GPL-3.0). An empty hand stays as it is. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class HandMixin {
    @Inject(
            method = "submitArmWithItem",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V",
                            ordinal = 0,
                            shift = At.Shift.AFTER))
    private void geode$place(
            PlayerRenderState player,
            FirstPersonHandsAndItemsRenderState state,
            float partialTicks,
            float xRot,
            InteractionHand hand,
            float attack,
            ItemStack stack,
            float height,
            PoseStack pose,
            SubmitNodeCollector out,
            int light,
            CallbackInfo info) {
        MixinCalls.Hand look = HotReloader.mixinCalls.hand();
        if (look != null && !stack.isEmpty()) {
            pose.translate(
                    hand == InteractionHand.MAIN_HAND ? look.x() : -look.x(), look.y(), look.z());
        }
    }

    @Inject(
            method = "submitArmWithItem",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void geode$size(
            PlayerRenderState player,
            FirstPersonHandsAndItemsRenderState state,
            float partialTicks,
            float xRot,
            InteractionHand hand,
            float attack,
            ItemStack stack,
            float height,
            PoseStack pose,
            SubmitNodeCollector out,
            int light,
            CallbackInfo info) {
        MixinCalls.Hand look = HotReloader.mixinCalls.hand();
        if (look != null) {
            pose.scale(look.size(), look.size(), look.size());
        }
    }
}
