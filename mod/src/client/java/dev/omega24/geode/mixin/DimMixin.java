package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(Screen.class)
abstract class DimMixin {
    @WrapMethod(method = "extractTransparentBackground")
    private void geode$dim(GuiGraphicsExtractor graphics, Operation<Void> draw) {
        if (HotReloader.mixinCalls.menuBlur() > 0) {
            graphics.blurBeforeThisStratum();
        }
        float dark = HotReloader.mixinCalls.menuDim();
        if (dark < 0) {
            draw.call(graphics);
        } else {
            graphics.fill(
                    0, 0, graphics.guiWidth(), graphics.guiHeight(), (int) (dark * 255) << 24);
        }
    }
}
