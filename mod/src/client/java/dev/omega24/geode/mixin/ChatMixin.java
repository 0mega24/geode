package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.omega24.geode.hud.ChatBox;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Puts the chat where the HUD has room for it, without the gray line before each message. */
@Mixin(ChatComponent.class)
abstract class ChatMixin {
    @ModifyReturnValue(method = "getHeight()I", at = @At("RETURN"))
    private int geode$height(int height) {
        return ChatBox.INSTANCE.isOurs() ? ChatBox.INSTANCE.height(height) : height;
    }

    @ModifyReturnValue(method = "getWidth()I", at = @At("RETURN"))
    private int geode$width(int width) {
        return ChatBox.INSTANCE.isOurs() ? ChatBox.INSTANCE.width(width) : width;
    }

    @ModifyExpressionValue(
            method =
                    "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
            at = @At(value = "CONSTANT", args = "intValue=40"))
    private int geode$bottom(int bottom) {
        return ChatBox.INSTANCE.isOurs() ? ChatBox.INSTANCE.bottom() : bottom;
    }

    @ModifyVariable(
            method =
                    "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
            at = @At("HEAD"),
            argsOnly = true)
    private ChatComponent.DisplayMode geode$peek(ChatComponent.DisplayMode mode) {
        return ChatBox.INSTANCE.isPeeking() ? ChatComponent.DisplayMode.FOREGROUND : mode;
    }

    @Inject(method = "addMessageToDisplayQueue", at = @At("HEAD"), cancellable = true)
    private void geode$only(GuiMessage message, CallbackInfo info) {
        if (!ChatBox.INSTANCE.shows(message)) {
            info.cancel();
        }
    }

    @ModifyVariable(method = "addMessage", at = @At("HEAD"), argsOnly = true)
    private @Nullable GuiMessageTag geode$tag(@Nullable GuiMessageTag tag) {
        return ChatBox.INSTANCE.isOurs() ? null : tag;
    }
}
