package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.omega24.geode.game.Menus;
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
    private void geode$slot(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, Operation<Void> draw) {
        Menus.INSTANCE.drawBehind(graphics, slot);
        float angle = Menus.INSTANCE.angle(slot);
        if (angle != 0) {
            graphics.pose().pushMatrix();
            graphics.pose().rotateAbout(angle, slot.x + 8, slot.y + 8);
        }
        draw.call(graphics, slot, mouseX, mouseY);
        if (angle != 0) {
            graphics.pose().popMatrix();
        }
        Menus.INSTANCE.drawOver(graphics, slot);
    }

    @Inject(
            method = "slotClicked(Lnet/minecraft/world/inventory/Slot;IILnet/minecraft/world/inventory/ContainerInput;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void geode$use(@Nullable Slot slot, int id, int button, ContainerInput input, CallbackInfo info) {
        if (Menus.INSTANCE.use(slot, this.menu.getCarried(), input, button)) {
            info.cancel();
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void geode$key(KeyEvent event, CallbackInfoReturnable<Boolean> info) {
        if (Menus.INSTANCE.press(event, this.hoveredSlot)) {
            info.setReturnValue(true);
        }
    }
}
