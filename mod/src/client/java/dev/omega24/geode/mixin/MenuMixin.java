package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Slots of menus: what is drawn on them, and clicks and keys before the server hears of them. */
@Mixin(AbstractContainerScreen.class)
abstract class MenuMixin {
    @Shadow @Final protected AbstractContainerMenu menu;
    @Shadow protected @Nullable Slot hoveredSlot;

    @WrapMethod(method = "extractSlot")
    private void geode$slot(
            GuiGraphicsExtractor graphics,
            Slot slot,
            int mouseX,
            int mouseY,
            Operation<Void> draw) {
        HotReloader.mixinCalls.slotBehind(graphics, slot);
        float time = HotReloader.mixinCalls.motion(slot);
        if (time >= 0) {
            HotReloader.mixinCalls.motionLight(graphics, slot, time);
            graphics.pose().pushMatrix();
            HotReloader.mixinCalls.motionMove(graphics, slot, time);
        }
        draw.call(graphics, slot, mouseX, mouseY);
        if (time >= 0) {
            graphics.pose().popMatrix();
        }
        HotReloader.mixinCalls.slotOver(graphics, slot);
    }

    @WrapOperation(
            method = {"extractSlotHighlightBack", "extractSlotHighlightFront"},
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/world/inventory/Slot;isHighlightable()Z"))
    private boolean geode$light(Slot slot, Operation<Boolean> original) {
        return !(this instanceof dev.omega24.geode.loader.OwnScreen) && original.call(slot);
    }

    @Inject(
            method =
                    "slotClicked(Lnet/minecraft/world/inventory/Slot;IILnet/minecraft/world/inventory/ContainerInput;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void geode$use(
            @Nullable Slot slot, int id, int button, ContainerInput input, CallbackInfo info) {
        if (HotReloader.mixinCalls.slotUse(slot, this.menu.getCarried(), input, button)) {
            info.cancel();
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void geode$key(KeyEvent event, CallbackInfoReturnable<Boolean> info) {
        if (HotReloader.mixinCalls.slotKey(event, this.hoveredSlot)) {
            info.setReturnValue(true);
        }
    }
}
