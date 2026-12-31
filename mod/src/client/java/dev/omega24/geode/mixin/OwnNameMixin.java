package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntityRenderer.class)
abstract class OwnNameMixin {
    @ModifyReturnValue(
            method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z",
            at = @At("RETURN"))
    private boolean geode$own(boolean shown, LivingEntity entity, double distance) {
        Minecraft game = Minecraft.getInstance();
        return shown
                || entity == game.player
                        && HotReloader.mixinCalls.showsOwnName()
                        && !game.options.getCameraType().isFirstPerson();
    }
}
