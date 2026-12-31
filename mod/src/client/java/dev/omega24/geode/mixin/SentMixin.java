package dev.omega24.geode.mixin;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.Packet;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Each packet that the game sends while you play. Only read. */
@Mixin(ClientCommonPacketListenerImpl.class)
abstract class SentMixin {
    @Inject(method = "send", at = @At("HEAD"))
    private void geode$sent(Packet<?> packet, CallbackInfo info) {
        HotReloader.mixinCalls.spare().sent(packet);
    }
}
