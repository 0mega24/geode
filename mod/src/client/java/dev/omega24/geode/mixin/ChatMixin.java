package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.util.FormattedCharSequence;

import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.function.Consumer;

/** Puts the chat where the HUD has room for it, without the gray line before each message. */
@Mixin(ChatComponent.class)
abstract class ChatMixin {
    @ModifyReturnValue(method = "getHeight()I", at = @At("RETURN"))
    private int geode$height(int height) {
        return HotReloader.mixinCalls.chatHeight(height);
    }

    @ModifyReturnValue(method = "getWidth()I", at = @At("RETURN"))
    private int geode$width(int width) {
        return HotReloader.mixinCalls.chatWidth(width);
    }

    @ModifyExpressionValue(
            method =
                    "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
            at = @At(value = "CONSTANT", args = "intValue=40"))
    private int geode$bottom(int bottom) {
        return HotReloader.mixinCalls.chatBottom(bottom);
    }

    @ModifyVariable(
            method =
                    "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
            at = @At("HEAD"),
            argsOnly = true)
    private ChatComponent.DisplayMode geode$peek(ChatComponent.DisplayMode mode) {
        return HotReloader.mixinCalls.chatPeeks() ? ChatComponent.DisplayMode.FOREGROUND : mode;
    }

    @Inject(method = "addMessageToDisplayQueue", at = @At("HEAD"), cancellable = true)
    private void geode$only(GuiMessage message, CallbackInfo info) {
        if (!HotReloader.mixinCalls.chatShows(message)) {
            info.cancel();
        }
    }

    @Inject(
            method = "addMessage",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/gui/components/ChatComponent;addMessageToDisplayQueue(Lnet/minecraft/client/multiplayer/chat/GuiMessage;)V"),
            cancellable = true)
    private void geode$takesPlace(CallbackInfo info, @Local GuiMessage message) {
        if (HotReloader.mixinCalls.chatTakesPlace(message)) {
            info.cancel();
        }
    }

    @ModifyVariable(method = "addMessage", at = @At("HEAD"), argsOnly = true)
    private @Nullable GuiMessageTag geode$tag(@Nullable GuiMessageTag tag) {
        return HotReloader.mixinCalls.chatIsOurs() ? null : tag;
    }

    @ModifyVariable(method = "addMessageToDisplayQueue", at = @At("HEAD"), argsOnly = true)
    private GuiMessage geode$mark(GuiMessage message) {
        return HotReloader.mixinCalls.chatMark(message);
    }

    @WrapOperation(
            method = "addMessageToDisplayQueue",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/multiplayer/chat/GuiMessage;splitLines(Lnet/minecraft/client/gui/Font;I)Ljava/util/List;"))
    private List<FormattedCharSequence> geode$rows(
            GuiMessage message,
            Font font,
            int width,
            Operation<List<FormattedCharSequence>> split) {
        return HotReloader.mixinCalls.chatRows(message, one -> split.call(one, font, width));
    }

    /**
     * The upper box first; the lower one is what the chat is for everything else, such as
     * scrolling.
     */
    @WrapMethod(
            method =
                    "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V")
    private void geode$boxes(
            ChatComponent.ChatGraphicsAccess graphics,
            int height,
            int ticks,
            ChatComponent.DisplayMode mode,
            Operation<Void> original) {
        geode$graphics = graphics;
        if (HotReloader.mixinCalls.chatHasBoxes()) {
            HotReloader.mixinCalls.chatUpper(() -> original.call(graphics, height, ticks, mode));
            geode$isPosed = true;
        }
        original.call(graphics, height, ticks, mode);
        geode$isPosed = false;
        geode$graphics = null;
    }

    @Unique private boolean geode$isPosed;
    @Unique private ChatComponent.@Nullable ChatGraphicsAccess geode$graphics;
    @Unique private float geode$away;

    @Inject(
            method = "forEachLine",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/gui/components/ChatComponent$LineConsumer;accept(Lnet/minecraft/client/multiplayer/chat/GuiMessage$Line;IF)V"))
    private void geode$slide(CallbackInfoReturnable<Integer> info, @Local GuiMessage.Line line) {
        geode$away = HotReloader.mixinCalls.chatSlide(line);
        geode$move(geode$away);
    }

    @Inject(
            method = "forEachLine",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/gui/components/ChatComponent$LineConsumer;accept(Lnet/minecraft/client/multiplayer/chat/GuiMessage$Line;IF)V",
                            shift = At.Shift.AFTER))
    private void geode$back(CallbackInfoReturnable<Integer> info) {
        geode$move(-geode$away);
    }

    @Unique
    private void geode$move(float right) {
        if (right != 0 && geode$graphics != null) {
            geode$graphics.updatePose(pose -> pose.translate(right, 0));
        }
    }

    /** Both boxes share one pose, and it may be scaled only once. */
    @WrapWithCondition(
            method =
                    "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;updatePose(Ljava/util/function/Consumer;)V"))
    private boolean geode$pose(
            ChatComponent.ChatGraphicsAccess graphics, Consumer<Matrix3x2f> change) {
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
        return HotReloader.mixinCalls.chatPart(lines);
    }

    @ModifyExpressionValue(
            method = {
                "forEachLine",
                "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V"
            },
            at =
                    @At(
                            value = "FIELD",
                            target =
                                    "Lnet/minecraft/client/gui/components/ChatComponent;chatScrollbarPos:I"))
    private int geode$scroll(int lines) {
        return HotReloader.mixinCalls.chatScroll(lines);
    }

    /** A line of the upper box does not move the lower one. */
    @WrapWithCondition(
            method = "addMessageToDisplayQueue",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/gui/components/ChatComponent;scrollChat(I)V"))
    private boolean geode$pushes(
            ChatComponent chat, int lines, @Local(argsOnly = true) GuiMessage message) {
        return HotReloader.mixinCalls.chatPushes(message);
    }

    @ModifyExpressionValue(
            method = {"addMessageToDisplayQueue", "addMessageToQueue"},
            at = @At(value = "CONSTANT", args = "intValue=100"))
    private int geode$kept(int most) {
        return HotReloader.mixinCalls.chatKept(most);
    }
}
