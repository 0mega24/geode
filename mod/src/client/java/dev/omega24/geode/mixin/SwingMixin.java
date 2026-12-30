package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.omega24.geode.engine.Boot;
import dev.omega24.geode.engine.Ports;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
abstract class SwingMixin {
    @ModifyReturnValue(method = "getModifiedSwingDuration", at = @At("RETURN"))
    private int geode$swing(int ticks) {
        Ports.Hand look = Boot.ports.hand();
        return look != null && look.swingTicks() > 0 && (Object) this instanceof LocalPlayer
                ? look.swingTicks()
                : ticks;
    }

    /** Only the picture: what the game sends to the server does not ask for it. */
    @ModifyReturnValue(method = "getSwingAnimation", at = @At("RETURN"))
    private float geode$pace(float swing, float partialTicks) {
        Float own = (Object) this instanceof LocalPlayer ? Boot.ports.swing(partialTicks) : null;
        return own != null ? own : swing;
    }
}
