package com.alaa.store;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Shared visual language. Gold is the default palette; five extra themes
 * swap the same tokens. Tajawal from assets, programmatic drawables only.
 *
 * Focus is the primary state on TV: every interactive element gets a
 * StateListDrawable whose focused state is a 3dp accent stroke over a slightly
 * lighter fill, so the remote user always sees where they are.
 */
public final class Ui {

    public static final String THEME_GOLD = "gold";
    public static final String THEME_MIDNIGHT = "midnight";
    public static final String THEME_LIGHT = "light";
    public static final String THEME_AMOLED = "amoled";
    public static final String THEME_CONTRAST = "contrast";
    public static final String THEME_OCEAN = "ocean";

    public static int BG = Color.parseColor("#0B0B0D");
    public static int CARD = Color.parseColor("#17171B");
    public static int CARD_FOCUSED = Color.parseColor("#23232B");
    public static int GOLD = Color.parseColor("#D4AF37");
    public static int GOLD_LIGHT = Color.parseColor("#E8C766");
    public static int TEXT = Color.parseColor("#F5F2EA");
    public static int TEXT_MUTED = Color.parseColor("#A8A29A");
    public static int TEXT_ON_GOLD = Color.parseColor("#1A1503");
    public static int GREEN = Color.parseColor("#2C6840");
    public static int RED = Color.parseColor("#C0392B");
    public static int DANGER_TEXT = Color.parseColor("#FF8A80");
    public static int BADGE_ON_GREEN = Color.parseColor("#F5F2EA");
    public static int BADGE_ON_RED = Color.parseColor("#F5F2EA");
    public static int BADGE_ON_UPDATE = Color.parseColor("#1A1503");
    public static int UPDATE_FILL = Color.parseColor("#D98E2B");
    public static int FOCUS_STROKE_DP = 3;

    private static String currentTheme = THEME_GOLD;
    private static Typeface fontRegular;
    private static Typeface fontMedium;
    private static Typeface fontBold;
    private static boolean fontsLoaded;

    private Ui() {
    }

    public static String currentTheme() {
        return currentTheme;
    }

    public static String[] themeIds() {
        return new String[]{
                THEME_GOLD, THEME_MIDNIGHT, THEME_LIGHT,
                THEME_AMOLED, THEME_CONTRAST, THEME_OCEAN
        };
    }

    public static boolean isKnownTheme(String id) {
        if (id == null) {
            return false;
        }
        String[] ids = themeIds();
        for (int i = 0; i < ids.length; i++) {
            if (ids[i].equals(id)) {
                return true;
            }
        }
        return false;
    }

    /** Applies a named palette. Unknown ids fall back to Gold. */
    public static void applyTheme(String id) {
        if (!isKnownTheme(id)) {
            id = THEME_GOLD;
        }
        currentTheme = id;
        Palette palette = Palette.of(id);
        BG = Color.parseColor(palette.bg);
        CARD = Color.parseColor(palette.card);
        CARD_FOCUSED = Color.parseColor(palette.cardFocused);
        GOLD = Color.parseColor(palette.gold);
        GOLD_LIGHT = Color.parseColor(palette.goldLight);
        TEXT = Color.parseColor(palette.text);
        TEXT_MUTED = Color.parseColor(palette.textMuted);
        TEXT_ON_GOLD = Color.parseColor(palette.textOnGold);
        GREEN = Color.parseColor(palette.green);
        RED = Color.parseColor(palette.red);
        DANGER_TEXT = Color.parseColor(palette.dangerText);
        BADGE_ON_GREEN = Color.parseColor(palette.badgeOnGreen);
        BADGE_ON_RED = Color.parseColor(palette.badgeOnRed);
        BADGE_ON_UPDATE = Color.parseColor(palette.badgeOnUpdate);
        UPDATE_FILL = Color.parseColor(palette.updateFill);
        FOCUS_STROKE_DP = palette.focusStrokeDp;
    }

    /** Loads Tajawal once from assets/fonts/. Falls back to system fonts. */
    public static synchronized void initFonts(Context context) {
        if (fontsLoaded) {
            return;
        }
        fontsLoaded = true;
        fontRegular = loadFont(context, "fonts/Tajawal-Regular.ttf", Typeface.DEFAULT);
        fontMedium = loadFont(context, "fonts/Tajawal-Medium.ttf", fontRegular);
        fontBold = loadFont(context, "fonts/Tajawal-Bold.ttf", fontMedium);
    }

    private static Typeface loadFont(Context context, String assetPath, Typeface fallback) {
        try {
            Typeface tf = Typeface.createFromAsset(context.getAssets(), assetPath);
            return tf != null ? tf : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    public static Typeface regular() {
        return fontRegular != null ? fontRegular : Typeface.DEFAULT;
    }

    public static Typeface medium() {
        return fontMedium != null ? fontMedium : regular();
    }

    public static Typeface bold() {
        return fontBold != null ? fontBold : medium();
    }

    public static int dp(Context context, float dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, context.getResources().getDisplayMetrics()));
    }

    public static GradientDrawable rounded(Context context, int fill, int strokeColor,
                                           float strokeDp, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(dp(context, radiusDp));
        if (strokeColor != 0 && strokeDp > 0) {
            d.setStroke(dp(context, strokeDp), strokeColor);
        }
        return d;
    }

    public static StateListDrawable focusableBackground(Context context, int fill,
                                                        int focusedFill, float radiusDp) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},
                rounded(context, focusedFill, GOLD, FOCUS_STROKE_DP, radiusDp));
        states.addState(new int[]{android.R.attr.state_pressed},
                rounded(context, focusedFill, GOLD, FOCUS_STROKE_DP, radiusDp));
        int idleStroke = THEME_CONTRAST.equals(currentTheme) ? TEXT : 0;
        float idleStrokeDp = THEME_CONTRAST.equals(currentTheme) ? 2f : 0f;
        states.addState(new int[]{},
                rounded(context, fill, idleStroke, idleStrokeDp, radiusDp));
        return states;
    }

    public static TextView text(Context context, String value, float sizeSp,
                                int color, Typeface typeface) {
        TextView tv = new TextView(context);
        tv.setText(value);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        tv.setTextColor(color);
        tv.setTypeface(typeface);
        tv.setIncludeFontPadding(true);
        return tv;
    }

    public static Button button(Context context, String label, boolean primary) {
        Button b = new Button(context);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        b.setTypeface(medium());
        b.setTextColor(primary ? TEXT_ON_GOLD : TEXT);
        b.setGravity(Gravity.CENTER);
        b.setFocusable(true);
        b.setClickable(true);
        b.setMinHeight(dp(context, 52));
        b.setMinimumHeight(dp(context, 52));
        b.setMinWidth(dp(context, 140));
        b.setMinimumWidth(dp(context, 140));
        int padH = dp(context, 24);
        int padV = dp(context, 12);
        b.setPadding(padH, padV, padH, padV);
        if (primary) {
            b.setBackground(focusableBackground(context, GOLD, GOLD_LIGHT, 12f));
        } else {
            b.setBackground(focusableBackground(context, CARD, CARD_FOCUSED, 12f));
        }
        return b;
    }

    public static TextView badge(Context context, String label, int fill, int textColor) {
        TextView tv = text(context, label, 14f, textColor, bold());
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(context, 14), dp(context, 5), dp(context, 14), dp(context, 5));
        tv.setBackground(rounded(context, fill, 0, 0f, 999f));
        return tv;
    }

    public static void makeFocusable(View v) {
        v.setFocusable(true);
        v.setClickable(true);
        // Touch mode otherwise rejects requestFocus on a plain layout, and the
        // first D-pad key then lands on a header button instead of the card.
        v.setFocusableInTouchMode(true);
    }

    /**
     * Grid card that can take D-pad focus in touch mode and still opens on the
     * first tap. A normal focusable-in-touch-mode view spends that first tap
     * only moving focus, which leaves the emulator test on the grid.
     */
    public static final class FocusLayout extends LinearLayout {
        public FocusLayout(Context context) {
            super(context);
            setFocusable(true);
            setFocusableInTouchMode(true);
            setClickable(true);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            boolean wasFocused = isFocused();
            boolean handled = super.onTouchEvent(event);
            if (event.getAction() == MotionEvent.ACTION_UP && !wasFocused && isFocused()) {
                performClick();
            }
            return handled;
        }
    }
}
