package br.com.irmandade.imdd.client;

import br.com.irmandade.imdd.net.TabChoosePayload;
import br.com.irmandade.imdd.tab.TabTheme;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Tela "Escolha o tab" (só para ADM, na CS 4). Mesmo estilo da tela de Dinamicas: texto e botões padrão. */
public class TabScreen extends Screen {
    private static final int RED = 0xFFE01B1B;
    private static final int BLUE = 0xFF1E9BFF;
    private static final int GRAY = 0xFFAAAAAA;
    private static final int MAGENTA = 0xFFFF00FF;

    private final String current;   // id do tab em uso; "" = padrão da CS 4 (Creative Squad)

    public TabScreen(String current) {
        super(Component.literal("Escolha o tab"));
        this.current = current == null || current.isEmpty() ? "creative" : current;
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int y = Math.max(8, (this.height - (TabTheme.IDS.size() * 24 + 110)) / 2);
        y = text(colored("ECLIPSE", RED).withStyle(s -> s.withBold(true)), cx, y) + 10;
        y = text(colored("Qual tab você quer?", BLUE).withStyle(s -> s.withBold(true)), cx, y) + 6;
        y = text(colored("ADM escolha o tab do seu servidor", GRAY), cx, y) + 12;

        for (String id : TabTheme.IDS) {
            boolean active = id.equals(current);
            Button b = Button.builder(Component.literal(active ? TabTheme.label(id) + " (atual)" : TabTheme.label(id)), btn -> {
                ClientPlayNetworking.send(new TabChoosePayload(id));
                Minecraft.getInstance().gui.setScreen(null);
            }).bounds(cx - 100, y, 200, 20).build();
            b.active = !active;
            this.addRenderableWidget(b);
            y += 24;
        }
        this.addRenderableWidget(Button.builder(Component.literal("Fechar"), btn -> Minecraft.getInstance().gui.setScreen(null))
                .bounds(cx - 100, y + 8, 200, 20).build());

        StringWidget credit = new StringWidget(colored("By:LucxBR_", MAGENTA), this.font);
        credit.setPosition(this.width - credit.getWidth() - 6, this.height - 14);
        this.addRenderableOnly(credit);
    }

    private static MutableComponent colored(String text, int color) {
        return Component.literal(text).withStyle(st -> st.withColor(color & 0xFFFFFF));
    }

    private int text(Component c, int cx, int y) {
        StringWidget w = new StringWidget(c, this.font);
        w.setPosition(cx - w.getWidth() / 2, y);
        this.addRenderableOnly(w);
        return y + 9;
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
