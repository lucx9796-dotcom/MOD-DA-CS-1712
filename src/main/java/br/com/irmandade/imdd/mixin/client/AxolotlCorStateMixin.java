package br.com.irmandade.imdd.mixin.client;

import br.com.irmandade.imdd.client.AxolotlCorState;
import net.minecraft.client.renderer.entity.state.AxolotlRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(AxolotlRenderState.class)
public abstract class AxolotlCorStateMixin implements AxolotlCorState {
    @Unique private String imdd$cor = "";

    @Override public String imdd$getCor() { return imdd$cor; }
    @Override public void imdd$setCor(String cor) { imdd$cor = cor; }
}
