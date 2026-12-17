package br.com.irmandade.imdd.mixin;

import br.com.irmandade.imdd.relic.RelicRegistry;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Relíquias (e, com /clava remover, a Clava e o Núcleo Pesado) não servem como ingrediente de receitas normais (só a receita especial do machado do Bizonho as usa). */
@Mixin(Ingredient.class)
public abstract class IngredientMixin {

    @Inject(method = "test(Lnet/minecraft/world/item/ItemStack;)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void imdd$semRelicias(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (stack != null && (RelicRegistry.isRelic(stack) || br.com.irmandade.imdd.cs4.Cs4Relics.isRelic(stack) || br.com.irmandade.imdd.clava.ClavaState.isBlocked(stack))) cir.setReturnValue(false);
    }
}
