package dev.omega24.geode.mixin;

import dev.omega24.geode.game.TallTooltip;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import org.joml.Vector2i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game puts the top of a tall tooltip above the screen, where nobody can read it. */
@Mixin(DefaultTooltipPositioner.class)
abstract class TooltipMixin {
    @Inject(method = "positionTooltip(IILorg/joml/Vector2i;II)V", at = @At("TAIL"))
    private void geode$place(int screenWidth, int screenHeight, Vector2i result, int width, int height, CallbackInfo info) {
        result.y = TallTooltip.INSTANCE.place(screenHeight, height, result.y);
    }
}
