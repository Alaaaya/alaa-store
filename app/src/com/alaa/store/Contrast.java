package com.alaa.store;

/**
 * WCAG 2 contrast ratio for two opaque sRGB colors.
 * No Android dependency, so the theme unit test can run on a plain JVM.
 */
public final class Contrast {

    private Contrast() {
    }

    public static double ratio(int foreground, int background) {
        double lighter = Math.max(luminance(foreground), luminance(background));
        double darker = Math.min(luminance(foreground), luminance(background));
        return (lighter + 0.05) / (darker + 0.05);
    }

    public static double ratioHex(String foreground, String background) {
        return ratio(parse(foreground), parse(background));
    }

    static int parse(String hex) {
        String h = hex.charAt(0) == '#' ? hex.substring(1) : hex;
        return (int) Long.parseLong(h, 16);
    }

    private static double luminance(int rgb) {
        double r = channel((rgb >> 16) & 0xFF);
        double g = channel((rgb >> 8) & 0xFF);
        double b = channel(rgb & 0xFF);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double channel(int value) {
        double c = value / 255.0;
        if (c <= 0.04045) {
            return c / 12.92;
        }
        return Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
