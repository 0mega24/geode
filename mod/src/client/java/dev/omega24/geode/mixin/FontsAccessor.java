package dev.omega24.geode.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.font.FontManager;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Minecraft.class)
public interface FontsAccessor {
    @Accessor("fontManager")
    FontManager geode$fonts();
}
