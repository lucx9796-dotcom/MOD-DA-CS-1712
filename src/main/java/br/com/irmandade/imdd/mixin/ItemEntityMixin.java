package br.com.irmandade.imdd.mixin;

import br.com.irmandade.imdd.expurgo.Expurgo;
import br.com.irmandade.imdd.hardcore.HardcoreState;
import br.com.irmandade.imdd.relic.RelicRegistry;
import net.minecraft.world.level.Level;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Item com unbreakable={} no chão: não toma dano (explosão, fogo, lava, cacto...) e não some por tempo. */
@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {

    @Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
    private void imdd$indestrutivel(ServerLevel level, DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (((ItemEntity) (Object) this).getItem().has(DataComponents.UNBREAKABLE)) {
            cir.setReturnValue(false);
        }
    }

    /** CS4: relíquia (indestrutível) que cai no void volta para o dono (ou o jogador mais próximo da dimensão). */
    @Inject(method = "tick", at = @At("HEAD"))
    private void imdd$cs4Void(CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        if (!(self.level() instanceof ServerLevel level) || !br.com.irmandade.imdd.dynamic.DynamicState.cs4Abilities()) return;
        if (self.getY() >= level.getMinY() - 16 || (!br.com.irmandade.imdd.cs4.Cs4Relics.isRelic(self.getItem())
                && br.com.irmandade.imdd.celestial.CelestialItems.idOf(self.getItem()).isEmpty())) return;
        // Quem jogou recebe de volta; se o dono morreu, vai para quem o matou (inventário -> Ender Chest)
        if (br.com.irmandade.imdd.relic.RelicVoid.handleVoid(level, self)) return;
        net.minecraft.world.entity.player.Player target = self.getOwner() instanceof net.minecraft.world.entity.player.Player o && o.level() == level ? o : level.getNearestPlayer(self, -1.0);
        if (target == null) return;
        self.setPos(target.getX(), target.getY() + 1.0, target.getZ());
        self.setDeltaMovement(Vec3.ZERO);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void imdd$semDespawn(CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        // Sem dinâmica escolhida: relíquia solta no chão é apagada
        if (!br.com.irmandade.imdd.dynamic.DynamicState.isSet() && self.level() instanceof ServerLevel && RelicRegistry.isRelic(self.getItem())) {
            self.discard();
            return;
        }
        if (self.getItem().has(DataComponents.UNBREAKABLE)) {
            self.setUnlimitedLifetime();
        }
        // Relíquia caindo no void do The End: destrói a relíquia e ativa o Hardcore
        if (self.level() instanceof ServerLevel level && level.dimension() == Level.END
                && self.getY() < level.getMinY() - 16 && !self.isRemoved() && br.com.irmandade.imdd.celestial.CelestialItems.idOf(self.getItem()).isEmpty() && RelicRegistry.isRelic(self.getItem())) {
            HardcoreState.onRelicVoid(level, self);
        }
        if (self.level() instanceof ServerLevel lv) br.com.irmandade.imdd.relic.RelicTracker.onItemTick(lv, self);
    }

    /** Nether star destruída pelo fogo/lava => Dia do Expurgo. */
    @Inject(method = "hurtServer", at = @At("RETURN"))
    private void imdd$expurgo(ServerLevel level, DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        ItemEntity self = (ItemEntity) (Object) this;
        if (self.isRemoved() && self.getItem().is(Items.NETHER_STAR) && source.is(DamageTypeTags.IS_FIRE)) {
            // quem ativou: o dono do item (quem jogou); sem dono, o jogador mais próximo (16 blocos)
            net.minecraft.server.level.ServerPlayer who = self.getOwner() instanceof net.minecraft.server.level.ServerPlayer sp ? sp
                    : (level.getNearestPlayer(self, 16.0) instanceof net.minecraft.server.level.ServerPlayer near ? near : null);
            Expurgo.onNetherStarBurned(level, new Vec3(self.getX(), self.getY(), self.getZ()), self.getItem().getCount(), who);
        }
    }
}
