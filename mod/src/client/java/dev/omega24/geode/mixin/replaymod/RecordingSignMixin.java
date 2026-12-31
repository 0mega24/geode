package dev.omega24.geode.mixin.replaymod;

import com.replaymod.recording.ReplayModRecording;
import com.replaymod.recording.gui.GuiRecordingControls;
import com.replaymod.recording.gui.GuiRecordingOverlay;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ReplayMod's own sign, which stands at a fixed place. By then ReplayMod knows that it records and
 * that you did not turn the sign off there. A ReplayMod that changed keeps its own.
 */
@Mixin(value = GuiRecordingOverlay.class, remap = false)
abstract class RecordingSignMixin {
    @Shadow @Final private GuiRecordingControls guiControls;

    @Inject(
            method = "renderRecordingIndicator",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/replaymod/recording/gui/GuiRecordingControls;isPaused()Z"),
            cancellable = true,
            require = 0)
    private void geode$draw(GuiGraphicsExtractor graphics, CallbackInfo info) {
        var packets = ReplayModRecording.instance.getConnectionEventHandler().getPacketListener();
        if (packets == null) return;
        if (!HotReloader.mixinCalls
                .spare()
                .drawsRecordingSign(guiControls.isPaused(), packets.getCurrentDuration()))
            info.cancel();
    }
}
