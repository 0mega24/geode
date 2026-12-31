package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.ScreenArea;

import org.spongepowered.asm.mixin.Mixin;

/** The game compares each new thing with all that was drawn before, to find the layer for it. */
@Mixin(GuiRenderState.class)
abstract class LayerMixin {
    @WrapMethod(method = "findAppropriateNode")
    private boolean geode$flat(ScreenArea area, Operation<Boolean> search) {
        return HotReloader.mixinCalls.isFlat() ? area.bounds() != null : search.call(area);
    }
}
