package dev.omega24.geode.test.mixin;

import dev.omega24.geode.test.WorldTexts;

import net.minecraft.gizmos.Gizmo;
import net.minecraft.gizmos.GizmoProperties;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** What a test wants to know of the texts in the world. */
@Mixin(Gizmos.class)
abstract class GizmosMixin {
    @Inject(method = "addGizmo", at = @At("HEAD"))
    private static void geode$text(Gizmo gizmo, CallbackInfoReturnable<GizmoProperties> info) {
        if (gizmo instanceof TextGizmo text) WorldTexts.add(text.text());
    }
}
