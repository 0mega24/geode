package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import dev.omega24.geode.loader.HotReloader;
import dev.omega24.geode.loader.OwnScreen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import org.joml.Matrix3x2f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** A page of ours that throws while it is made or drawn gives way to the menu of the game. */
@Mixin(Screen.class)
abstract class BrokenPageMixin {
    @WrapMethod(method = "init(II)V")
    private void geode$init(int width, int height, Operation<Void> init) {
        geode$try(() -> init.call(width, height));
    }

    @WrapMethod(method = "extractRenderStateWithTooltipAndSubtitles")
    private void geode$draw(
            GuiGraphicsExtractor graphics,
            int mouseX,
            int mouseY,
            float part,
            Operation<Void> draw) {
        Matrix3x2f before = new Matrix3x2f(graphics.pose());
        if (!geode$try(() -> draw.call(graphics, mouseX, mouseY, part))) {
            graphics.pose().set(before);
        }
    }

    /** Returns false when it threw. */
    @Unique
    private boolean geode$try(Runnable run) {
        Screen screen = (Screen) (Object) this;
        if (!(screen instanceof OwnScreen)) {
            run.run();
            return true;
        }
        if (HotReloader.mixinCalls.isBroken(screen)) {
            return true;
        }
        try {
            run.run();
            return true;
        } catch (RuntimeException | LinkageError error) {
            HotReloader.mixinCalls.broke(screen, error);
            return false;
        }
    }
}
