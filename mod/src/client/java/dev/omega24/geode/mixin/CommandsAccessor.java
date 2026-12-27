package dev.omega24.geode.mixin;

import com.mojang.brigadier.tree.CommandNode;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** To put our own completion in the place of a command that the server names. */
@Mixin(value = CommandNode.class, remap = false)
public interface CommandsAccessor {
    @Accessor("children")
    Map<String, CommandNode<?>> geode$children();

    @Accessor("literals")
    Map<String, CommandNode<?>> geode$literals();
}
