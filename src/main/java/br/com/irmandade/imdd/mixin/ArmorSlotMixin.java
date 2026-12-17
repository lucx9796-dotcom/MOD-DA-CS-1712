package br.com.irmandade.imdd.mixin;

import br.com.irmandade.imdd.season.Seasons;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Slot de armadura recusa netherite para quem está bloqueado (renegado ou bandeira vencida). */
@Mixin(targets = "net.minecraft.world.inventory.ArmorSlot")
public abstract class ArmorSlotMixin {

    @Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true, require = 0)
    private void imdd$semNetherite(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (((Slot) (Object) this).container instanceof Inventory inv && Seasons.isNetheriteArmor(stack) && Seasons.armorBlocked(inv.player)) {
            cir.setReturnValue(false);
        }
    }
}
