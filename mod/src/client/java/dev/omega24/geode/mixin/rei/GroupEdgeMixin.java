package dev.omega24.geode.mixin.rei;

import dev.omega24.geode.engine.Boot;
import me.shedaniel.rei.impl.client.gui.widget.entrylist.CollapsedEntriesBorderRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** The line around items that belong together. */
@Mixin(value = CollapsedEntriesBorderRenderer.class, remap = false)
abstract class GroupEdgeMixin {
    @ModifyArg(method = "render", at = @At(value = "INVOKE", target = "Lme/shedaniel/rei/api/client/gui/compat/GuiGraphics;fillGradient(IIIIII)V"), index = 4)
    private int geode$color4(int color) { return Boot.ports.listColor(color); }

    @ModifyArg(method = "render", at = @At(value = "INVOKE", target = "Lme/shedaniel/rei/api/client/gui/compat/GuiGraphics;fillGradient(IIIIII)V"), index = 5)
    private int geode$color5(int color) { return Boot.ports.listColor(color); }
}
