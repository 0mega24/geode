package dev.omega24.geode.mixin;

import net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip;
import net.minecraft.util.FormattedCharSequence;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A tooltip comes as finished lines; the text tells which of them are ours. */
@Mixin(ClientTextTooltip.class)
public interface TooltipTextAccessor {
    @Accessor("text")
    FormattedCharSequence geode$text();
}
