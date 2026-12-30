package com.alaa.store;

/**
 * Checks every theme's text, badge, and focus pairs against WCAG AA:
 * 4.5:1 for text and badges, 3:1 for the focus stroke.
 */
public final class ThemeContrastTest {

    private static int fails;

    private ThemeContrastTest() {
    }

    public static int run() {
        fails = 0;
        String[] ids = Palette.ids();
        for (int i = 0; i < ids.length; i++) {
            checkTheme(Palette.of(ids[i]));
        }
        return fails;
    }

    private static void checkTheme(Palette p) {
        text(p, "text on background", p.text, p.bg);
        text(p, "text on card", p.text, p.card);
        text(p, "text on focused card", p.text, p.cardFocused);
        text(p, "muted text on background", p.textMuted, p.bg);
        text(p, "muted text on card", p.textMuted, p.card);
        text(p, "muted text on focused card", p.textMuted, p.cardFocused);
        text(p, "gold text on background", p.gold, p.bg);
        text(p, "gold text on card", p.gold, p.card);
        text(p, "gold text on focused card", p.gold, p.cardFocused);
        text(p, "gold-light text on background", p.goldLight, p.bg);
        text(p, "gold-light text on card", p.goldLight, p.card);
        text(p, "gold-light text on focused card", p.goldLight, p.cardFocused);
        text(p, "primary button text", p.textOnGold, p.gold);
        text(p, "focused primary button text", p.textOnGold, p.goldLight);
        text(p, "danger text on card", p.dangerText, p.card);
        text(p, "danger text on background", p.dangerText, p.bg);
        text(p, "open badge", p.badgeOnGreen, p.green);
        text(p, "failed badge", p.badgeOnRed, p.red);
        text(p, "update badge", p.badgeOnUpdate, p.updateFill);
        focus(p, "focus stroke on background", p.gold, p.bg);
        focus(p, "focus stroke on card", p.gold, p.card);
        focus(p, "focus stroke on focused card", p.gold, p.cardFocused);
    }

    private static void text(Palette p, String name, String fg, String bg) {
        check(p.id + " " + name, Contrast.ratioHex(fg, bg), 4.5);
    }

    private static void focus(Palette p, String name, String fg, String bg) {
        check(p.id + " " + name, Contrast.ratioHex(fg, bg), 3.0);
    }

    private static void check(String name, double ratio, double minimum) {
        if (ratio + 1e-9 >= minimum) {
            System.out.println("PASS " + name + " " + String.format(java.util.Locale.US, "%.2f", ratio));
        } else {
            fails++;
            System.out.println("FAIL " + name + " " + String.format(java.util.Locale.US, "%.2f", ratio)
                    + " < " + minimum);
        }
    }
}
