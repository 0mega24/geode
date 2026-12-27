package dev.omega24.geode.mixin;

import dev.omega24.geode.game.Boards;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.EffectsInInventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** On SkyBlock the vanilla effects are always the same few, and their list stands in the way of the item list. */
@Mixin(EffectsInInventory.class)
abstract class EffectsMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void geode$hide(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo info) {
        if (Boards.INSTANCE.getPlace().getInSkyBlock()) {
            info.cancel();
        }
    }
}
