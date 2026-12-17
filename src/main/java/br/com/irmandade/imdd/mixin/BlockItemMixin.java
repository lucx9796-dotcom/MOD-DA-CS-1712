package br.com.irmandade.imdd.mixin;

import br.com.irmandade.imdd.cs4.Cs4Relics;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Relíquia CS4 não vira bloco (o lampião colocado e quebrado voltaria como item comum). */
@Mixin(BlockItem.class)
public abstract class BlockItemMixin {

    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void imdd$naoColocar(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (Cs4Relics.isRelic(context.getItemInHand())) cir.setReturnValue(InteractionResult.FAIL);
    }
}
