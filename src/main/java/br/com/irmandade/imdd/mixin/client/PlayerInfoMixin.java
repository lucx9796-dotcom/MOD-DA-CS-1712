package br.com.irmandade.imdd.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** O jogo guarda o PlayerInfo em cache; sem o cache, a skin do disfarce (Relógio) muda na hora. */
@Mixin(AbstractClientPlayer.class)
public abstract class PlayerInfoMixin {

    @Inject(method = "getPlayerInfo", at = @At("HEAD"), cancellable = true)
    private void imdd$semCache(CallbackInfoReturnable<PlayerInfo> cir) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) return;
        PlayerInfo info = connection.getPlayerInfo(((AbstractClientPlayer) (Object) this).getUUID());
        if (info != null) cir.setReturnValue(info);
    }
}
