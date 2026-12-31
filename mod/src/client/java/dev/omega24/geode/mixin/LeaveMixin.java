package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** You leave a menu. */
@Mixin(LocalPlayer.class)
abstract class LeaveMixin {
    @WrapOperation(
            method = "closeContainer",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/multiplayer/ClientPacketListener;send(Lnet/minecraft/network/protocol/Packet;)V"))
    private void geode$leave(
            ClientPacketListener connection, Packet<?> packet, Operation<Void> send) {
        if (!HotReloader.mixinCalls.wasClosed()) {
            send.call(connection, packet);
        }
    }
}
