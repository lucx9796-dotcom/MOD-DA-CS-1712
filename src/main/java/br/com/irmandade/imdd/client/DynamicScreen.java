package br.com.irmandade.imdd.client;

import br.com.irmandade.imdd.dynamic.DynamicState;
import br.com.irmandade.imdd.net.DynamicChoosePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;
import java.util.Map;

/**
 * Tela "Dinamicas" (só para ADM): cada série abre suas temporadas. Temporada sem id ainda avisa que não está disponível.
 * Juntar dinâmicas é por comando (/dinamica juntar cs4 cs3); aqui as juntadas aparecem como "(atual)".
 * Montada só com widgets padrão (texto e botão).
 */
public class DynamicScreen extends Screen {
    private static final int RED = 0xFFE01B1B;
    private static final int BLUE = 0xFF1E9BFF;
    private static final int GRAY = 0xFFAAAAAA;
    private static final int MAGENTA = 0xFFFF00FF;

    /** Botão de temporada; dynamic = null quando ainda não existe. */
    private record Season(String label, String dynamic) {}

    private static final Map<String, List<Season>> SERIES = Map.of(
            "IMDD", List.of(
                    new Season("IMDD 1", DynamicState.IMDD1), new Season("IMDD 2", DynamicState.IMDD2), new Season("IMDD 3", null),
                    new Season("IMDD 4", DynamicState.IMDD4), new Season("IMDD 5.1", DynamicState.IMDD), new Season("IMDD 5.2", DynamicState.IMDD)),
            "CS", List.of(
                    new Season("CS 1", DynamicState.CS1), new Season("CS 2", null), new Season("CS 3", DynamicState.CS3),
                    new Season("CS 4", DynamicState.CS4), new Season("CS 5", DynamicState.CS5)),
            "Cosmo", List.of(new Season("Cosmo 1", DynamicState.COSMO1), new Season("Cosmo 2", DynamicState.COSMO2)),
            "Guardians", List.of(new Season("Guardians Origens", DynamicState.ORIGENS), new Season("Aurora I", DynamicState.AURORA1),
                    new Season("Aurora II", DynamicState.AURORA2), new Season("Aurora SMP", DynamicState.AURORASMP)),
            "Eclipse", List.of(new Season("Life-Steal", DynamicState.LIFESTEAL), new Season("Effects SMP", DynamicState.EFFECTS), new Season("Itens Celestial", DynamicState.CELESTIAL),
                    new Season("Estruturas", DynamicState.ESTRUTURAS), new Season("Hardcore", DynamicState.HARDCORE)));

    private final String current;          // "" = servidor ainda sem dinâmica (não dá para fechar a tela)
    private String series = "";            // "" = tela inicial; senão, chave de SERIES
    private String notice = "";            // aviso de temporada indisponível

    public DynamicScreen(String current) {
        super(Component.literal("Dinamicas"));
        this.current = current;
    }

    /** current pode trazer várias dinâmicas juntadas ("cs4+cs3"); true se esta é uma delas. */
    private boolean isActive(String id) {
        return id != null && ("+" + current + "+").contains("+" + id + "+");
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        if (series.isEmpty()) initSeries(cx);
        else initSeasons(cx);

        StringWidget credit = new StringWidget(colored("By:LucxBR_", MAGENTA), this.font);
        credit.setPosition(this.width - credit.getWidth() - 6, this.height - 14);
        this.addRenderableOnly(credit);
    }

    private void initSeries(int cx) {
        int y = Math.max(8, (this.height - 215) / 2);
        y = text(colored("ECLIPSE", RED).withStyle(s -> s.withBold(true)), cx, y) + 10;
        y = text(colored("Dinamicas", BLUE).withStyle(s -> s.withBold(true)), cx, y) + 6;
        y = text(colored("ADM escolha uma dinamica para seu servidor", GRAY), cx, y) + 12;

        for (String name : new String[]{"IMDD", "CS", "Cosmo", "Guardians", "Eclipse"}) {
            boolean isCurrent = SERIES.get(name).stream().anyMatch(s -> isActive(s.dynamic()));
            y = button(isCurrent ? name + " (atual)" : name, cx, y, () -> show(name)) + 4;
        }
        y = text(colored(current.contains("+") ? "Juntas: " + current.replace("+", " + ") : "Para juntar: /dinamica juntar cs4 cs3", GRAY), cx, y + 6);
        if (!notice.isEmpty()) text(colored(notice, RED), cx, y + 6);
    }

    private void initSeasons(int cx) {
        List<Season> seasons = SERIES.get(series);
        int y = Math.max(4, (this.height - (seasons.size() * 22 + 70)) / 2);
        y = text(colored("Escolha a temporada da serie", BLUE).withStyle(s -> s.withBold(true)), cx, y) + 8;

        for (Season season : seasons) {
            String label = season.label();
            boolean active = isActive(season.dynamic());
            Button b = Button.builder(Component.literal(active ? label + " (atual)" : label), btn -> {
                if (season.dynamic() != null) ClientPlayNetworking.send(new DynamicChoosePayload(season.dynamic()));   // o servidor responde fechando a tela
                else unavailable(label);
            }).bounds(cx - 100, y, 200, 20).build();
            b.active = !(active && current.equals(season.dynamic()));   // juntadas: clicar numa delas separa e fica só com ela
            this.addRenderableWidget(b);
            y += 22;
        }

        if (!notice.isEmpty()) text(colored(notice, RED), cx, y + 2);
        button("Voltar", cx, y + 16, () -> show(""));
    }

    private void unavailable(String name) {
        notice = name + " não está disponível.";
        this.rebuildWidgets();
    }

    private void show(String next) {
        series = next;
        notice = "";
        this.rebuildWidgets();
    }

    private static MutableComponent colored(String text, int color) {
        return Component.literal(text).withStyle(st -> st.withColor(color & 0xFFFFFF));   // 26.2+: a cor vem do estilo do texto
    }

    /** Linha de texto centralizada; devolve o y logo abaixo dela. */
    private int text(Component c, int cx, int y) {
        StringWidget w = new StringWidget(c, this.font);
        w.setPosition(cx - w.getWidth() / 2, y);
        this.addRenderableOnly(w);
        return y + 9;
    }

    /** Botão centralizado; devolve o y logo abaixo dele. */
    private int button(String label, int cx, int y, Runnable action) {
        this.addRenderableWidget(Button.builder(Component.literal(label), btn -> action.run()).bounds(cx - 100, y, 200, 20).build());
        return y + 20;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return !current.isEmpty();   // sem dinâmica escolhida a tela fica até o ADM decidir
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
