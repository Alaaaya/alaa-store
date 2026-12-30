package com.alaa.store;

/**
 * Theme color tokens as hex strings. Ui copies these into its runtime ints.
 * Kept free of Android types so the contrast unit test can read every theme.
 */
public final class Palette {

    public final String id;
    public final String bg;
    public final String card;
    public final String cardFocused;
    public final String gold;
    public final String goldLight;
    public final String text;
    public final String textMuted;
    public final String textOnGold;
    public final String green;
    public final String red;
    public final String dangerText;
    public final String badgeOnGreen;
    public final String badgeOnRed;
    public final String badgeOnUpdate;
    public final String updateFill;
    public final int focusStrokeDp;

    private Palette(String id, String bg, String card, String cardFocused,
                    String gold, String goldLight, String text, String textMuted,
                    String textOnGold, String green, String red, String dangerText,
                    String badgeOnGreen, String badgeOnRed, String badgeOnUpdate,
                    int focusStrokeDp) {
        this.id = id;
        this.bg = bg;
        this.card = card;
        this.cardFocused = cardFocused;
        this.gold = gold;
        this.goldLight = goldLight;
        this.text = text;
        this.textMuted = textMuted;
        this.textOnGold = textOnGold;
        this.green = green;
        this.red = red;
        this.dangerText = dangerText;
        this.badgeOnGreen = badgeOnGreen;
        this.badgeOnRed = badgeOnRed;
        this.badgeOnUpdate = badgeOnUpdate;
        this.updateFill = "#D98E2B";
        this.focusStrokeDp = focusStrokeDp;
    }

    public static String[] ids() {
        return new String[]{"gold", "midnight", "light", "amoled", "contrast", "ocean"};
    }

    public static Palette of(String id) {
        if ("midnight".equals(id)) {
            return new Palette(id, "#0E141B", "#17202A", "#223140",
                    "#7BA3B5", "#A8C5D1", "#E6EEF2", "#8FA3AD",
                    "#0B1218", "#2C6840", "#C0392B", "#FF8A80",
                    "#E6EEF2", "#E6EEF2", "#0B1218", 3);
        }
        if ("light".equals(id)) {
            // Gold and gold-light are darkened so they work as text on cream
            // and as the focused primary fill under light button text.
            return new Palette(id, "#F4F1EA", "#FFFFFF", "#E8E2D6",
                    "#7A5E10", "#6E5410", "#1C1A16", "#5E584E",
                    "#FFF8E8", "#2F6B40", "#A33228", "#A33228",
                    "#FFFFFF", "#FFFFFF", "#1C1A16", 3);
        }
        if ("amoled".equals(id)) {
            return new Palette(id, "#000000", "#0A0A0A", "#161616",
                    "#D4AF37", "#E8C766", "#F5F2EA", "#B0AAA0",
                    "#1A1503", "#2C6840", "#C0392B", "#FF8A80",
                    "#F5F2EA", "#F5F2EA", "#1A1503", 3);
        }
        if ("contrast".equals(id)) {
            // Open/failed badges are bright fills; black label text clears 4.5:1.
            return new Palette(id, "#000000", "#000000", "#1A1A1A",
                    "#FFFF00", "#FFFF66", "#FFFFFF", "#FFFFFF",
                    "#000000", "#00FF66", "#FF3355", "#FF3355",
                    "#000000", "#000000", "#000000", 4);
        }
        if ("ocean".equals(id)) {
            return new Palette(id, "#071820", "#0D2833", "#143848",
                    "#3DB8C5", "#7AD4DC", "#E7F6F8", "#8BB4BC",
                    "#042026", "#2C6840", "#C0392B", "#FF8A80",
                    "#E7F6F8", "#E7F6F8", "#042026", 3);
        }
        return new Palette("gold", "#0B0B0D", "#17171B", "#23232B",
                "#D4AF37", "#E8C766", "#F5F2EA", "#A8A29A",
                "#1A1503", "#2C6840", "#C0392B", "#FF8A80",
                "#F5F2EA", "#F5F2EA", "#1A1503", 3);
    }
}
