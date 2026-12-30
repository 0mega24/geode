package dev.omega24.geode.mixin;

import com.mojang.brigadier.tree.CommandNode;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/** To put our own completion in the place of a command that the server names. */
@Mixin(value = CommandNode.class, remap = false)
public interface CommandsAccessor {
    @Accessor("children")
    Map<String, CommandNode<?>> geode$children();

    @Accessor("literals")
    Map<String, CommandNode<?>> geode$literals();
}
