package br.com.irmandade.imdd.tab;

import br.com.irmandade.imdd.dynamic.DynamicState;

/** Cor, logo, cupom e site do tab conforme a dinâmica ativa. IMDD usa o tab como está no tab.json. */
public final class TabTheme {
    private record Theme(String color, String logo, String coupon, String site) {}

    private static final Theme CREATIVE = new Theme("&#FFD21F", "\ue903", "CSQUAD", "creativesquad.gg");
    private static final Theme CELESTIAL = new Theme("&#A12EFF", "\ue902", "ECLIPSE", "eclipse.gg");
    private static final Theme ECLIPSE = new Theme("&#FF2222", "\ue901", "ECLIPSE", "eclipse.gg");

    private static final Theme COSMO = new Theme("&#FF00FF", "\ue904", "COSMO", "cosmo.gg");

    private static final Theme GUARDIANS = new Theme("&#2EE6C5", "\ue905", "GUARDIANS", "guardians.gg");

    private TabTheme() {}

    private static Theme current() {
        // em dinâmicas juntadas vale a primeira desta ordem
        if (DynamicState.is(DynamicState.CS1) || DynamicState.is(DynamicState.CS3)
                || DynamicState.is(DynamicState.CS4) || DynamicState.is(DynamicState.CS5)) return CREATIVE;
        if (DynamicState.is(DynamicState.COSMO1) || DynamicState.is(DynamicState.COSMO2)) return COSMO;
        if (DynamicState.is(DynamicState.ORIGENS) || DynamicState.is(DynamicState.AURORA1)
                || DynamicState.is(DynamicState.AURORA2) || DynamicState.is(DynamicState.AURORASMP)) return GUARDIANS;
        if (DynamicState.is(DynamicState.CELESTIAL)) return CELESTIAL;
        if (DynamicState.is(DynamicState.LIFESTEAL) || DynamicState.is(DynamicState.EFFECTS)
                || DynamicState.is(DynamicState.ESTRUTURAS) || DynamicState.is(DynamicState.HARDCORE)) return ECLIPSE;
        return null;
    }

    public static String apply(String line) {
        Theme t = current();
        if (t == null) return line;
        if (line.trim().equals("%linha%")) return t.color() + "%linha%";
        return line.replace("ポ", t.logo())
                .replace("&b", t.color())
                .replace("IRMANDADE", t.coupon())
                .replace("irmandade.gg", t.site());
    }
}
