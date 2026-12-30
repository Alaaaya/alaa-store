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
    public static int GREEN = Color.parseColor("#3E7C4F");
    public static int RED = Color.parseColor("#C0392B");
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
        FOCUS_STROKE_DP = 3;
        if (THEME_MIDNIGHT.equals(id)) {
            BG = Color.parseColor("#0E141B");
            CARD = Color.parseColor("#17202A");
            CARD_FOCUSED = Color.parseColor("#223140");
            GOLD = Color.parseColor("#7BA3B5");
            GOLD_LIGHT = Color.parseColor("#A8C5D1");
            TEXT = Color.parseColor("#E6EEF2");
            TEXT_MUTED = Color.parseColor("#8FA3AD");
            TEXT_ON_GOLD = Color.parseColor("#0B1218");
            GREEN = Color.parseColor("#3E7C4F");
            RED = Color.parseColor("#C0392B");
        } else if (THEME_LIGHT.equals(id)) {
            BG = Color.parseColor("#F4F1EA");
            CARD = Color.parseColor("#FFFFFF");
            CARD_FOCUSED = Color.parseColor("#E8E2D6");
            GOLD = Color.parseColor("#8A6A12");
            GOLD_LIGHT = Color.parseColor("#C4A24A");
            TEXT = Color.parseColor("#1C1A16");
            TEXT_MUTED = Color.parseColor("#5E584E");
            TEXT_ON_GOLD = Color.parseColor("#FFF8E8");
            GREEN = Color.parseColor("#2F6B40");
            RED = Color.parseColor("#A33228");
        } else if (THEME_AMOLED.equals(id)) {
            BG = Color.parseColor("#000000");
            CARD = Color.parseColor("#0A0A0A");
            CARD_FOCUSED = Color.parseColor("#161616");
            GOLD = Color.parseColor("#D4AF37");
            GOLD_LIGHT = Color.parseColor("#E8C766");
            TEXT = Color.parseColor("#F5F2EA");
            TEXT_MUTED = Color.parseColor("#B0AAA0");
            TEXT_ON_GOLD = Color.parseColor("#1A1503");
            GREEN = Color.parseColor("#3E7C4F");
            RED = Color.parseColor("#C0392B");
        } else if (THEME_CONTRAST.equals(id)) {
            BG = Color.parseColor("#000000");
            CARD = Color.parseColor("#000000");
            CARD_FOCUSED = Color.parseColor("#1A1A1A");
            GOLD = Color.parseColor("#FFFF00");
            GOLD_LIGHT = Color.parseColor("#FFFF66");
            TEXT = Color.parseColor("#FFFFFF");
            TEXT_MUTED = Color.parseColor("#FFFFFF");
            TEXT_ON_GOLD = Color.parseColor("#000000");
            GREEN = Color.parseColor("#00FF66");
            RED = Color.parseColor("#FF3355");
            FOCUS_STROKE_DP = 4;
        } else if (THEME_OCEAN.equals(id)) {
            BG = Color.parseColor("#071820");
            CARD = Color.parseColor("#0D2833");
            CARD_FOCUSED = Color.parseColor("#143848");
            GOLD = Color.parseColor("#3DB8C5");
            GOLD_LIGHT = Color.parseColor("#7AD4DC");
            TEXT = Color.parseColor("#E7F6F8");
            TEXT_MUTED = Color.parseColor("#8BB4BC");
            TEXT_ON_GOLD = Color.parseColor("#042026");
            GREEN = Color.parseColor("#3E7C4F");
            RED = Color.parseColor("#C0392B");
        } else {
            BG = Color.parseColor("#0B0B0D");
            CARD = Color.parseColor("#17171B");
            CARD_FOCUSED = Color.parseColor("#23232B");
            GOLD = Color.parseColor("#D4AF37");
            GOLD_LIGHT = Color.parseColor("#E8C766");
            TEXT = Color.parseColor("#F5F2EA");
            TEXT_MUTED = Color.parseColor("#A8A29A");
            TEXT_ON_GOLD = Color.parseColor("#1A1503");
            GREEN = Color.parseColor("#3E7C4F");
            RED = Color.parseColor("#C0392B");
        }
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
