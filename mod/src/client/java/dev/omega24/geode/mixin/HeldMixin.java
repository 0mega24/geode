package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Another slot of the hotbar in your hand, by a key, the wheel or the server. */
@Mixin(Inventory.class)
abstract class HeldMixin {
    @Shadow private int selected;
    @Shadow @Final public Player player;

    @WrapMethod(method = "setSelectedSlot")
    private void geode$held(int slot, Operation<Void> select) {
        int before = this.selected;
        select.call(slot);
        if (before != slot && this.player.isLocalPlayer()) {
            HotReloader.mixinCalls.spare().held(slot);
        }
    }
}
