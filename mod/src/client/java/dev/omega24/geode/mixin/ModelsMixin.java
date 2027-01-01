package dev.omega24.geode.mixin;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The picture of a block. Sodium asks here too. */
@Mixin(BlockStateModelSet.class)
abstract class ModelsMixin {
    @ModifyVariable(method = "get", at = @At("HEAD"), argsOnly = true)
    private BlockState geode$look(BlockState block) {
        return HotReloader.mixinCalls.spare().looksLike(block);
    }
}
