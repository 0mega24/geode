package dev.omega24.geode.mixin.rei;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;

import dev.omega24.geode.loader.HotReloader;
import dev.omega24.geode.loader.MixinCalls.ItemListElement;

import me.shedaniel.rei.api.client.gui.compat.GuiGraphics;
import me.shedaniel.rei.impl.client.gui.widget.TabWidget;

import net.minecraft.resources.Identifier;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The kinds of recipes above a recipe page. */
@Mixin(value = TabWidget.class, remap = false)
abstract class TabMixin {
    @Shadow public boolean selected;
    @Unique private boolean geode$isFirst;

    @Inject(method = "render", at = @At("HEAD"))
    private void geode$begin(
            GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
        geode$isFirst = true;
    }

    // REI draws a light one and a dark one over it; ours is one.
    @WrapWithCondition(
            method = "render",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lme/shedaniel/rei/api/client/gui/compat/GuiGraphics;blit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIIII)V"))
    private boolean geode$draw(
            GuiGraphics graphics,
            RenderPipeline pipeline,
            Identifier texture,
            int x,
            int y,
            float u,
            float v,
            int width,
            int height,
            int fullWidth,
            int fullHeight,
            int color) {
        boolean isFirst = geode$isFirst;
        geode$isFirst = false;
        return !HotReloader.mixinCalls.listDraws(
                graphics,
                ItemListElement.TAB,
                x,
                y,
                isFirst ? width : 0,
                isFirst ? height : 0,
                selected);
    }
}
