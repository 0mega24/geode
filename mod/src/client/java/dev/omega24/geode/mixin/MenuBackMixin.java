package dev.omega24.geode.mixin;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The picture of a chest or of your bag, with the dark behind it. */
@Mixin({ContainerScreen.class, InventoryScreen.class})
abstract class MenuBackMixin {
    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    private void geode$back(
            GuiGraphicsExtractor graphics, int mouseX, int mouseY, float part, CallbackInfo info) {
        if (!HotReloader.mixinCalls
                .spare()
                .drawsMenuBack((AbstractContainerScreen<?>) (Object) this)) {
            info.cancel();
        }
    }
}
