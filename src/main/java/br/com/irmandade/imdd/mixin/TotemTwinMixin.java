package br.com.irmandade.imdd.mixin;

import br.com.irmandade.imdd.cs4.Cs4Twins;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Capacete dos Gêmeos: gastar o totem também conta como golpe fatal para o parceiro. */
@Mixin(LivingEntity.class)
public abstract class TotemTwinMixin {

    @Inject(method = "checkTotemDeathProtection", at = @At("RETURN"))
    private void imdd$totemDoGemeo(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && (Object) this instanceof ServerPlayer p) Cs4Twins.onFatal(p, source);
    }
}
