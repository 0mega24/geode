package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Menus that the server opens and closes. */
@Mixin(ClientPacketListener.class)
abstract class OpeningMixin {
    @WrapOperation(
            method = "handleOpenScreen",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/gui/screens/MenuScreens;create(Lnet/minecraft/world/inventory/MenuType;Lnet/minecraft/client/Minecraft;ILnet/minecraft/network/chat/Component;)V"))
    private void geode$open(
            MenuType<?> type, Minecraft minecraft, int id, Component title, Operation<Void> open) {
        HotReloader.mixinCalls.opens(() -> open.call(type, minecraft, id, title));
    }

    @WrapOperation(
            method = "handleContainerClose",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/player/LocalPlayer;clientSideCloseContainer()V"))
    private void geode$close(LocalPlayer player, Operation<Void> close) {
        if (!HotReloader.mixinCalls.delaysClose()) {
            close.call(player);
        }
    }
}
