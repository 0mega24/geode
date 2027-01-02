package dev.omega24.geode.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

@Mixin(ChatComponent.class)
public interface ChatAccessor {
    @SuppressWarnings("DoNotCallSuggester")
    @Accessor("BOTTOM_MARGIN")
    static int geode$bottom() {
        throw new AssertionError();
    }

    @Accessor("allMessages")
    List<GuiMessage> geode$all();

    @Accessor("trimmedMessages")
    List<GuiMessage.Line> geode$lines();

    @Accessor("chatScrollbarPos")
    int geode$scroll();

    @Invoker("refreshTrimmedMessages")
    void geode$refresh();
}
