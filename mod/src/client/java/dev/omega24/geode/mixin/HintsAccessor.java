package dev.omega24.geode.mixin;

import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.util.FormattedCharSequence;

import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** What the game says about a command while you write it: the hint, or the list in its place. */
@Mixin(CommandSuggestions.class)
public interface HintsAccessor {
    @Accessor("commandUsage")
    List<FormattedCharSequence> geode$usage();

    @Accessor("suggestions")
    CommandSuggestions.@Nullable SuggestionsList geode$list();
}
