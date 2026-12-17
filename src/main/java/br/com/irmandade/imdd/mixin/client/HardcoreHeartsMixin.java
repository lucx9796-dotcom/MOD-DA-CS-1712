package br.com.irmandade.imdd.mixin.client;

import br.com.irmandade.imdd.client.ImddClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hardcore por jogador: o cliente guarda o mundo como "hardcore" (LevelData#isHardcore) só para desenhar os corações de hardcore
 * e para a tela de morte do hardcore (sem "Renascer"). O servidor decide quem está no Hardcore e avisa pelo HardcorePayload.
 * ATENÇÃO (26.3, não compilado): alvo assumido = ClientLevel$ClientLevelData#isHardcore. Com require = 0 o mixin é ignorado
 * em silêncio se o nome mudou (aí os corações só não mudam).
 */
@Pseudo
@Mixin(targets = "net.minecraft.client.multiplayer.ClientLevel$ClientLevelData")
public abstract class HardcoreHeartsMixin {

    @Inject(method = "isHardcore", at = @At("HEAD"), cancellable = true, require = 0)
    private void imdd$hardcore(CallbackInfoReturnable<Boolean> cir) {
        if (ImddClient.hardcoreActive()) cir.setReturnValue(true);
    }
}
