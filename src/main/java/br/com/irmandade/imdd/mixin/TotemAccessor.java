package br.com.irmandade.imdd.mixin;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Usa o totem do jogador do mesmo jeito que o jogo (gasta o item, efeitos e animação). */
@Mixin(LivingEntity.class)
public interface TotemAccessor {
    @Invoker("checkTotemDeathProtection")
    boolean imdd$checkTotem(DamageSource source);
}
