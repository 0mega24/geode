package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.client.resources.palette.PalettedTextureManager;
import net.minecraft.world.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Function;

/**
 * The picture of a trim on worn armor. The first lookup in the method is that of the armor itself.
 */
@Mixin(EquipmentLayerRenderer.class)
abstract class TrimTextureMixin {
    @WrapOperation(
            method = "renderLayers*",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Ljava/util/function/Function;apply(Ljava/lang/Object;)Ljava/lang/Object;",
                            ordinal = 1))
    private Object geode$texture(
            Function<Object, Object> textures,
            Object key,
            Operation<Object> get,
            @Local(argsOnly = true) EquipmentClientInfo.LayerType layer,
            @Local(argsOnly = true) ItemStack stack) {
        PalettedTextureManager.Handle usual =
                (PalettedTextureManager.Handle) get.call(textures, key);
        return HotReloader.mixinCalls.trimTexture(stack, layer, usual);
    }
}
