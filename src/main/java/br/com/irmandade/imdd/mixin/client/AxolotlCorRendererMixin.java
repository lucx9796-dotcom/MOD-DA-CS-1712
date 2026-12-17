package br.com.irmandade.imdd.mixin.client;

import br.com.irmandade.imdd.Imdd;
import br.com.irmandade.imdd.axolotl.AxolotlCores;
import br.com.irmandade.imdd.client.AxolotlCorState;
import net.minecraft.client.renderer.entity.AxolotlRenderer;
import net.minecraft.client.renderer.entity.state.AxolotlRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AxolotlRenderer.class)
public abstract class AxolotlCorRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/animal/axolotl/Axolotl;Lnet/minecraft/client/renderer/entity/state/AxolotlRenderState;F)V", at = @At("TAIL"))
    private void imdd$lerCor(Axolotl a, AxolotlRenderState state, float delta, CallbackInfo ci) {
        ((AxolotlCorState) state).imdd$setCor(a.getAttachedOrElse(AxolotlCores.COR, ""));
    }

    @Inject(method = "getTextureLocation(Lnet/minecraft/client/renderer/entity/state/AxolotlRenderState;)Lnet/minecraft/resources/Identifier;",
            at = @At("HEAD"), cancellable = true)
    private void imdd$textura(AxolotlRenderState state, CallbackInfoReturnable<Identifier> cir) {
        String cor = ((AxolotlCorState) state).imdd$getCor();
        // o filhote usa outro formato de textura no 26.x, então fica com a original
        if (!cor.isEmpty() && !state.isBaby)
            cir.setReturnValue(Identifier.fromNamespaceAndPath(Imdd.MOD_ID, "textures/entity/axolotl/" + cor + ".png"));
    }
}
