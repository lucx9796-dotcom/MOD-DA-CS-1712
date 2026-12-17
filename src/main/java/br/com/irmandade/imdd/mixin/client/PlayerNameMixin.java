package br.com.irmandade.imdd.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Nick acima da cabeça: segue o nome da lista de jogadores (que muda com o Relógio Lendário). */
@Mixin(Player.class)
public abstract class PlayerNameMixin {

    @Inject(method = "getName", at = @At("HEAD"), cancellable = true)
    private void imdd$nomeAtual(CallbackInfoReturnable<Component> cir) {
        Player self = (Player) (Object) this;
        if (self.level() == null || !self.level().isClientSide()) return;
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) return;
        PlayerInfo info = connection.getPlayerInfo(self.getUUID());
        if (info != null) cir.setReturnValue(Component.literal(info.getProfile().name()));
    }
}
