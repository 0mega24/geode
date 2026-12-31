package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.platform.NativeImage;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.gui.font.providers.BitmapProvider;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BitmapProvider.Definition.class)
abstract class LettersMixin {
    @ModifyExpressionValue(
            method = "load",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/mojang/blaze3d/platform/NativeImage;read(Ljava/io/InputStream;)Lcom/mojang/blaze3d/platform/NativeImage;"))
    private NativeImage geode$letters(
            NativeImage plain,
            @Local(argsOnly = true) ResourceManager manager,
            @Local Identifier file) {
        return HotReloader.mixinCalls.letters(manager, file, plain);
    }
}
