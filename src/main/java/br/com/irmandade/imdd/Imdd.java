package br.com.irmandade.imdd;

import br.com.irmandade.imdd.expurgo.Expurgo;
import br.com.irmandade.imdd.expurgo.ExpurgoCommand;
import br.com.irmandade.imdd.net.ExpurgoPayload;
import br.com.irmandade.imdd.relic.ModBlocks;
import br.com.irmandade.imdd.relic.RelicAbilities;
import br.com.irmandade.imdd.relic.RelicEffects;
import br.com.irmandade.imdd.relic.RelicRegistry;
import br.com.irmandade.imdd.relic.RelicsCommand;
import br.com.irmandade.imdd.relic.SpyEffect;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Imdd implements ModInitializer {
    public static final String MOD_ID = "imdd";
    public static final Logger LOGGER = LoggerFactory.getLogger("IMDD");

    @Override
    public void onInitialize() {
        ModBlocks.register();
        PayloadTypeRegistry.clientboundPlay().register(br.com.irmandade.imdd.net.DynamicOpenPayload.TYPE, br.com.irmandade.imdd.net.DynamicOpenPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(br.com.irmandade.imdd.net.DynamicChoosePayload.TYPE, br.com.irmandade.imdd.net.DynamicChoosePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(br.com.irmandade.imdd.net.TabOpenPayload.TYPE, br.com.irmandade.imdd.net.TabOpenPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(br.com.irmandade.imdd.net.TabChoosePayload.TYPE, br.com.irmandade.imdd.net.TabChoosePayload.CODEC);
        br.com.irmandade.imdd.tab.TabChoice.init();
        br.com.irmandade.imdd.dynamic.DynamicState.init();   // antes dos demais: decide quem pode entrar
        br.com.irmandade.imdd.relic.ModRecipes.register();
        SpyEffect.register();
        // Fabric API 26.1: playS2C() -> clientboundPlay()
        PayloadTypeRegistry.clientboundPlay().register(ExpurgoPayload.TYPE, ExpurgoPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(br.com.irmandade.imdd.net.HardcorePayload.TYPE, br.com.irmandade.imdd.net.HardcorePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(br.com.irmandade.imdd.vanish.VanishPayload.TYPE, br.com.irmandade.imdd.vanish.VanishPayload.CODEC);
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, env) -> { br.com.irmandade.imdd.dynamic.DynamicCommand.register(dispatcher); RelicsCommand.register(dispatcher); ExpurgoCommand.register(dispatcher); br.com.irmandade.imdd.tab.TabCommand.register(dispatcher); br.com.irmandade.imdd.pvp.PvpCommand.register(dispatcher); br.com.irmandade.imdd.vanish.VanishCommand.register(dispatcher); br.com.irmandade.imdd.hardcore.HardcoreCommand.register(dispatcher); br.com.irmandade.imdd.spawn.SpawnCommand.register(dispatcher); br.com.irmandade.imdd.season.Seasons.register(dispatcher); br.com.irmandade.imdd.estruturas.EstruturasCommand.register(dispatcher); br.com.irmandade.imdd.clava.ClavaCommand.register(dispatcher); br.com.irmandade.imdd.axolotl.AxolotlCores.register(dispatcher); br.com.irmandade.imdd.effects.EffectsSmp.register(dispatcher); br.com.irmandade.imdd.nick.NickCommand.register(dispatcher); });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> { RelicRegistry.load(server.registryAccess()); br.com.irmandade.imdd.cs4.Cs4Relics.load(server.registryAccess()); });
        RelicEffects.init();
        br.com.irmandade.imdd.celestial.CelestialAbilities.init();
        br.com.irmandade.imdd.cs4.Cs4Effects.init();
        br.com.irmandade.imdd.cs4.Cs4Abilities.init();
        br.com.irmandade.imdd.cs4.Cs4Twins.init();
        br.com.irmandade.imdd.cs4.Cs4Players.init();
        br.com.irmandade.imdd.nick.NickState.init();
        br.com.irmandade.imdd.relic.RelicVoid.init();
        br.com.irmandade.imdd.relic.RelicTracker.init();
        RelicAbilities.init();
        br.com.irmandade.imdd.relic.WarGod.init();
        br.com.irmandade.imdd.relic.StomperVault.init();
        br.com.irmandade.imdd.relic.WardenRelic.init();
        br.com.irmandade.imdd.relic.UniqueRelics.init();
        br.com.irmandade.imdd.relic.SpearRelic.init();
        Expurgo.init();
        br.com.irmandade.imdd.relic.RelicDelivery.init();
        br.com.irmandade.imdd.pvp.PvpState.init();
        br.com.irmandade.imdd.vanish.VanishState.init();
        br.com.irmandade.imdd.hardcore.HardcoreState.init();
        br.com.irmandade.imdd.hardcore.HardcoreSeason.init();
        br.com.irmandade.imdd.effects.EffectsSmp.init();
        br.com.irmandade.imdd.hardcore.RelicPurge.init();
        br.com.irmandade.imdd.spawn.SpawnState.init();
        br.com.irmandade.imdd.season.Seasons.init();
        br.com.irmandade.imdd.estruturas.Estruturas.init();
        br.com.irmandade.imdd.clava.ClavaState.init();
        br.com.irmandade.imdd.axolotl.AxolotlCores.init();
        LOGGER.info("ECLIPSE carregado.");
    }
}
