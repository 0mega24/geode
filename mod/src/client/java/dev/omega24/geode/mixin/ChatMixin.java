package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.omega24.geode.hud.ChatBox;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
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

    @ModifyVariable(method = "addMessageToDisplayQueue", at = @At("HEAD"), argsOnly = true)
    private GuiMessage geode$mark(GuiMessage message) {
        return ChatBox.INSTANCE.mark(message);
    }

    /** The upper box first; the lower one is what the chat is for everything else, such as scrolling. */
    @WrapMethod(method = "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V")
    private void geode$boxes(
            ChatComponent.ChatGraphicsAccess graphics,
            int height,
            int ticks,
            ChatComponent.DisplayMode mode,
            Operation<Void> original) {
        if (ChatBox.INSTANCE.getHasBoxes()) {
            ChatBox.INSTANCE.upper(() -> original.call(graphics, height, ticks, mode));
            geode$isPosed = true;
        }
        original.call(graphics, height, ticks, mode);
        geode$isPosed = false;
    }

    @Unique
    private boolean geode$isPosed;

    /** Both boxes share one pose, and it may be scaled only once. */
    @WrapWithCondition(
            method = "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;updatePose(Ljava/util/function/Consumer;)V"))
    private boolean geode$pose(ChatComponent.ChatGraphicsAccess graphics, Consumer<Matrix3x2f> change) {
        return !geode$isPosed;
    }

    @ModifyExpressionValue(
            method = {
                "forEachLine",
                "scrollChat",
                "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V"
            },
            at =
                    @At(
                            value = "FIELD",
                            target =
                                    "Lnet/minecraft/client/gui/components/ChatComponent;trimmedMessages:Ljava/util/List;"))
    private List<GuiMessage.Line> geode$part(List<GuiMessage.Line> lines) {
        return ChatBox.INSTANCE.part(lines);
    }

    @ModifyExpressionValue(
            method = {
                "forEachLine",
                "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V"
            },
            at =
                    @At(
                            value = "FIELD",
                            target = "Lnet/minecraft/client/gui/components/ChatComponent;chatScrollbarPos:I"))
    private int geode$scroll(int lines) {
        return ChatBox.INSTANCE.scroll(lines);
    }

    @ModifyExpressionValue(
            method = {"addMessageToDisplayQueue", "addMessageToQueue"},
            at = @At(value = "CONSTANT", args = "intValue=100"))
    private int geode$kept(int most) {
        return ChatBox.KEPT;
    }
}
