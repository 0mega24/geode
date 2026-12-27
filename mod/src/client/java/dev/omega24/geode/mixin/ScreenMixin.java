package dev.omega24.geode.mixin;

import dev.omega24.geode.game.Menus;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Our own screen for a menu of the server. */
@Mixin(Gui.class)
abstract class ScreenMixin {
    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private @Nullable Screen geode$dress(@Nullable Screen screen) {
        return Menus.INSTANCE.dress(screen);
    }
}
