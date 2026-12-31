package dev.omega24.geode.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;

import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Our own menus have another size, and the item list keeps clear of it. */
@Mixin(AbstractContainerScreen.class)
public interface MenuSizeAccessor {
    @Mutable
    @Accessor("imageWidth")
    void geode$width(int width);

    @Mutable
    @Accessor("imageHeight")
    void geode$height(int height);

    @Accessor("imageWidth")
    int geode$width();

    @Accessor("imageHeight")
    int geode$height();

    @Accessor("leftPos")
    int geode$left();

    @Accessor("topPos")
    int geode$top();

    @Accessor("hoveredSlot")
    @Nullable Slot geode$pointed();
}
