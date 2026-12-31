package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.resources.Identifier;

import org.joml.Vector2i;
import org.joml.Vector2ic;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * The size of a tooltip at the mouse. The game also puts the top of a tall one above the screen,
 * where nobody can read it.
 */
@Mixin(GuiGraphicsExtractor.class)
abstract class TooltipMixin {
    @WrapMethod(method = "tooltip")
    private void geode$keepPose(
            Font font,
            List<ClientTooltipComponent> lines,
            int x,
            int y,
            ClientTooltipPositioner positioner,
            @Nullable Identifier style,
            boolean hasGap,
            Operation<Void> draw) {
        GuiGraphicsExtractor graphics = (GuiGraphicsExtractor) (Object) this;
        // REI draws the tooltips of its list by itself, before the game says that it is time for
        // them.
        HotReloader.mixinCalls.underTooltip(graphics);
        if (positioner instanceof DefaultTooltipPositioner
                && HotReloader.mixinCalls.tooltipDraws(graphics, lines, x, y)) {
            return;
        }
        graphics.pose().pushMatrix();
        draw.call(font, lines, x, y, positioner, style, hasGap);
        graphics.pose().popMatrix();
    }

    /** Only here the height is known. All others stand at a button, in the pixels of the screen. */
    @WrapOperation(
            method = "tooltip",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;positionTooltip(IIIIII)Lorg/joml/Vector2ic;"))
    private Vector2ic geode$place(
            ClientTooltipPositioner positioner,
            int screenWidth,
            int screenHeight,
            int x,
            int y,
            int width,
            int height,
            Operation<Vector2ic> place) {
        if (!(positioner instanceof DefaultTooltipPositioner)) {
            return place.call(positioner, screenWidth, screenHeight, x, y, width, height);
        }
        int free = HotReloader.mixinCalls.tooltipRoom(screenHeight);
        float size = HotReloader.mixinCalls.tooltipSize(free, height);
        ((GuiGraphicsExtractor) (Object) this).pose().scale(size, size);
        int room = (int) (free / size);
        Vector2ic at =
                place.call(
                        positioner,
                        (int) (screenWidth / size),
                        room,
                        (int) (x / size),
                        (int) (y / size),
                        width,
                        height);
        return new Vector2i(at.x(), HotReloader.mixinCalls.tooltipTop(room, height, at.y()));
    }
}
