package br.com.irmandade.imdd.mixin.client;

import br.com.irmandade.imdd.client.DragonGlint;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Com o Dragão Lendário na cabeça, o jogo não desenha a cabeça comum: quem desenha (com brilho) é o DragonGlint. */
@Mixin(LivingEntityRenderer.class)
public abstract class DragonHeadMixin {

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("TAIL"))
    private void imdd$semCabecaComum(LivingEntity entity, LivingEntityRenderState state, float partialTick, CallbackInfo ci) {
        if (state instanceof HumanoidRenderState && DragonGlint.isRelic(entity.getItemBySlot(EquipmentSlot.HEAD))) {
            DragonGlint.hideVanillaSkull(state);
        }
    }
}
