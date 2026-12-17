package br.com.irmandade.imdd.mixin;

import br.com.irmandade.imdd.season.Seasons;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** CS 3: a bandeira não entra no baú do fim. */
@Mixin(Slot.class)
public abstract class SlotMixin {

    @Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true, require = 0)
    private void imdd$bandeiraForaDoEnder(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (((Slot) (Object) this).container instanceof PlayerEnderChestContainer && !Seasons.bannerOwner(stack).isEmpty()) {
            cir.setReturnValue(false);
        }
    }
}
