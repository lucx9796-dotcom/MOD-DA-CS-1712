package br.com.irmandade.imdd.client;

import br.com.irmandade.imdd.net.ExpurgoPayload;
import br.com.irmandade.imdd.net.HardcorePayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Cliente: a marca d'água é uma entrada do F3 (imdd:marca_dagua), configurável no F3+F6. */
public class ImddClient implements ClientModInitializer {
    private static final Identifier MARCA = Identifier.fromNamespaceAndPath("imdd", "marca_dagua");
    private static final String LINE1 = "§dIrmandade By LucxMC";
    private static final String LINE2 = "§c-. .. -. --. ..- . -- / . ... - .- / ... . --. ..- .-. --- /";
    private static volatile long endMs = 0;
    private static volatile boolean hardcore = false;
    private static volatile boolean caus = false;

    public static boolean causActive() { return caus; }

    /** true se o servidor colocou ESTE jogador no modo Hardcore (corações de hardcore). */
    public static boolean hardcoreActive() { return hardcore; }

    /** true enquanto o Dia do Expurgo está ativo (o servidor envia o tempo restante). */
    public static boolean expurgoActive() {
        return endMs > System.currentTimeMillis();
    }

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(ExpurgoPayload.TYPE, (payload, context) -> {
            caus = payload.caus();
            endMs = payload.remainingMillis() > 0 ? System.currentTimeMillis() + payload.remainingMillis() : 0;
        });
        ClientPlayNetworking.registerGlobalReceiver(HardcorePayload.TYPE, (payload, context) -> hardcore = payload.active());
        ClientPlayNetworking.registerGlobalReceiver(br.com.irmandade.imdd.net.DynamicOpenPayload.TYPE, (payload, context) -> {
            Minecraft mc = context.client();
            if (!payload.show()) { if (mc.gui.screen() instanceof DynamicScreen) mc.gui.setScreen(null); return; }
            if (!(mc.gui.screen() instanceof DynamicScreen)) mc.gui.setScreen(new DynamicScreen(payload.current()));
        });
        ClientPlayNetworking.registerGlobalReceiver(br.com.irmandade.imdd.net.TabOpenPayload.TYPE, (payload, context) -> {
            Minecraft mc = context.client();
            if (!(mc.gui.screen() instanceof TabScreen)) mc.gui.setScreen(new TabScreen(payload.current()));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> { endMs = 0; hardcore = false; });
        TranslucentBlocks.register();
        VanishClient.init();
        DragonGlint.init();
        registerWatermark();
    }

    private static void registerWatermark() {
        DebugScreenEntries.register(MARCA, new DebugScreenEntry() {
            @Override
            public void display(DebugScreenDisplayer lines, Level level, LevelChunk clientChunk, LevelChunk serverChunk) {
                lines.addToGroup(MARCA, List.of(LINE1, LINE2));
            }

            @Override
            public boolean isAllowed(boolean reducedDebugInfo) { return true; }
        });

        // Entrada nova vem desligada: na primeira vez deixa "no F3". Depois vale o que o jogador escolher no F3+F6.
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            Path flag = FabricLoader.getInstance().getConfigDir().resolve("imdd/marca_dagua_f3.flag");
            if (Files.exists(flag)) return;
            client.debugEntries.setStatus(MARCA, DebugScreenEntryStatus.IN_OVERLAY);
            try {
                Files.createDirectories(flag.getParent());
                Files.createFile(flag);
            } catch (IOException ignored) {}   // sem o arquivo, só volta a ligar na próxima abertura
        });
    }
}
