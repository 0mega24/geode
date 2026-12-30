package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.font.GlyphInfo;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** A full pixel of shadow is too heavy under the smooth letters. */
@Mixin(targets = "net.minecraft.client.gui.font.providers.BitmapProvider$Glyph")
abstract class BitmapGlyphMixin {
    @Shadow @Final private float scale;

    @ModifyReturnValue(method = "info", at = @At("RETURN"))
    private GlyphInfo geode$thinShadow(GlyphInfo info) {
        if (scale > 0.25f) return info;
        return new GlyphInfo() {
            @Override
            public float getAdvance() {
                return info.getAdvance();
            }

            @Override
            public float getShadowOffset() {
                return 2 / 3f;
            }
        };
    }
}
