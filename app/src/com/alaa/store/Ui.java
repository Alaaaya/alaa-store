package com.alaa.store;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

/**
 * Shared visual language: black/charcoal + warm gold, Tajawal from assets,
 * programmatic drawables only (no XML, no blur, no heavy animation).
 *
 * Focus is the primary state on TV: every interactive element gets a
 * StateListDrawable whose focused state is a 3dp gold stroke over a slightly
 * lighter fill, so the remote user always sees where they are.
 */
public final class Ui {

    public static final int BG = Color.parseColor("#0B0B0D");
    public static final int CARD = Color.parseColor("#17171B");
    public static final int CARD_FOCUSED = Color.parseColor("#23232B");
    public static final int GOLD = Color.parseColor("#D4AF37");
    public static final int GOLD_LIGHT = Color.parseColor("#E8C766");
    public static final int TEXT = Color.parseColor("#F5F2EA");
    public static final int TEXT_MUTED = Color.parseColor("#A8A29A");
    public static final int TEXT_ON_GOLD = Color.parseColor("#1A1503");
    public static final int GREEN = Color.parseColor("#3E7C4F");
    public static final int RED = Color.parseColor("#C0392B");

    private static Typeface fontRegular;
    private static Typeface fontMedium;
    private static Typeface fontBold;
    private static boolean fontsLoaded;

    private Ui() {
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
            // Missing/corrupt font asset must never crash the store.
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

    /** dp -> px using the display density (TV densities vary; never assume). */
    public static int dp(Context context, float dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, context.getResources().getDisplayMetrics()));
    }

    /** Rounded rectangle drawable. strokeColor == 0 means no stroke. */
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

    /**
     * Background for a focusable element: default fill, and when focused a
     * lighter fill with a clear 3dp gold frame. Pressed looks like focused.
     */
    public static StateListDrawable focusableBackground(Context context, int fill,
                                                        int focusedFill, float radiusDp) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},
                rounded(context, focusedFill, GOLD, 3f, radiusDp));
        states.addState(new int[]{android.R.attr.state_pressed},
                rounded(context, focusedFill, GOLD, 3f, radiusDp));
        states.addState(new int[]{},
                rounded(context, fill, 0, 0f, radiusDp));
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

    /**
     * A remote-friendly button. Primary = gold fill, dark text.
     * Secondary = charcoal fill, light text. Both get the gold focus frame.
     */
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

    /** Small pill badge (Install / Update / Open / self marker). */
    public static TextView badge(Context context, String label, int fill, int textColor) {
        TextView tv = text(context, label, 14f, textColor, bold());
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(context, 14), dp(context, 5), dp(context, 14), dp(context, 5));
        tv.setBackground(rounded(context, fill, 0, 0f, 999f));
        return tv;
    }

    /** Makes a view a proper D-pad target. */
    public static void makeFocusable(View v) {
        v.setFocusable(true);
        v.setClickable(true);
    }
}
