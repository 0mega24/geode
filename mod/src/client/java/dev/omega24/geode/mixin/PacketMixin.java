package dev.omega24.geode.mixin;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The one place where every packet passes on the main thread, after the game has used it. */
@Mixin(targets = "net.minecraft.network.PacketProcessor$ListenerAndPacket")
abstract class PacketMixin {
    @Shadow @Final private PacketListener listener;
    @Shadow @Final private Packet<?> packet;

    @Inject(method = "handle", at = @At("TAIL"))
    private void geode$handled(CallbackInfo info) {
        if (this.listener instanceof ClientPacketListener) {
            HotReloader.mixinCalls.packet(this.packet);
        }
    }
}
