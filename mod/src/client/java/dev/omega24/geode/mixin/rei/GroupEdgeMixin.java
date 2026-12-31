package dev.omega24.geode.mixin.rei;

import dev.omega24.geode.loader.HotReloader;

import me.shedaniel.rei.impl.client.gui.widget.entrylist.CollapsedEntriesBorderRenderer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The line around items that belong together; ours is a part of their ground. */
@Mixin(value = CollapsedEntriesBorderRenderer.class, remap = false)
abstract class GroupEdgeMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void geode$none(CallbackInfo info) {
        if (HotReloader.mixinCalls.listIsOurs()) info.cancel();
    }
}
