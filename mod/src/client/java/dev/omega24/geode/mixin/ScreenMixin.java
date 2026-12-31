package dev.omega24.geode.mixin;

import com.mojang.blaze3d.platform.Window;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;

import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Our own screen for a menu of the server, and how large menus are. */
@Mixin(Gui.class)
abstract class ScreenMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private @Nullable Screen screen;

    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private @Nullable Screen geode$dress(@Nullable Screen screen) {
        return HotReloader.mixinCalls.dress(screen);
    }

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void geode$hold(@Nullable Screen screen, CallbackInfo info) {
        if (HotReloader.mixinCalls.holds(screen)) {
            info.cancel();
        }
    }

    /** Before the new screen asks how much room it has. */
    @Inject(
            method = "setScreen",
            at =
                    @At(
                            value = "FIELD",
                            target =
                                    "Lnet/minecraft/client/gui/Gui;screen:Lnet/minecraft/client/gui/screens/Screen;",
                            opcode = Opcodes.PUTFIELD,
                            shift = At.Shift.AFTER))
    private void geode$scale(@Nullable Screen screen, CallbackInfo info) {
        Window window = this.minecraft.getWindow();
        int wanted =
                HotReloader.mixinCalls.guiScale(
                        this.screen, this.minecraft.options.guiScale().get());
        int scale = window.calculateScale(wanted, this.minecraft.isEnforceUnicode());
        if (scale != window.getGuiScale()) {
            window.setGuiScale(scale);
        }
    }
}
