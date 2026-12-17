package br.com.irmandade.imdd.mixin;

import com.mojang.authlib.GameProfile;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Permite trocar o perfil (nome + skin) do jogador: usado pelo Relógio Lendário. */
@Mixin(Player.class)
public interface PlayerProfileAccessor {
    @Mutable
    @Accessor("gameProfile")
    void imdd$setGameProfile(GameProfile profile);
}
