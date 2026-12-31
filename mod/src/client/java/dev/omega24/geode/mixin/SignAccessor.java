package dev.omega24.geode.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * What you type for the bazaar and the auctions. Its keys and pictures come from the events of the
 * screen.
 */
@Mixin(AbstractSignEditScreen.class)
public interface SignAccessor {
    @Accessor("messages")
    String[] geode$lines();

    /** Puts [text] in the line that you are in, as if you had typed it. */
    @Invoker("setMessage")
    void geode$write(String text);
}
