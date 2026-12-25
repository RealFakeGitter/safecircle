package com.buddyapps.safecircle;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Small helpers for building a clean UI in code, using only Android framework classes. */
final class Ui {
    // Native dark palette. The app is always dark, whatever the system theme or colour settings are.
    static final int NAVY = Color.parseColor("#60A5FA");
    static final int NAVY_2 = Color.parseColor("#93C5FD");
    static final int TEAL = Color.parseColor("#14B8A6");
    static final int TEAL_DARK = Color.parseColor("#5EEAD4");
    static final int TEAL_LIGHT = Color.parseColor("#113534");
    static final int BG = Color.parseColor("#0B1220");
    static final int CARD = Color.parseColor("#111A2B");
    static final int TEXT = Color.parseColor("#E6EDF7");
    static final int TEXT_2 = Color.parseColor("#C3CEDF");
    static final int MUTED = Color.parseColor("#93A4BD");
    static final int HINT = Color.parseColor("#7486A0");
    static final int LINE = Color.parseColor("#233149");
    static final int LINE_2 = Color.parseColor("#33455F");
    static final int FIELD = Color.parseColor("#0D1626");
    static final int ON_ACCENT = Color.parseColor("#04211E");
    static final int AMBER = Color.parseColor("#FBBF24");
    static final int AMBER_BG = Color.parseColor("#2A2110");
    static final int AMBER_LINE = Color.parseColor("#6B4E16");
    static final int RED = Color.parseColor("#F87171");
    static final int RED_BG = Color.parseColor("#2B1418");
    static final int RED_LINE = Color.parseColor("#7F2A33");
    static final int RED_FILL = Color.parseColor("#DC2626");
    static final int GREEN = Color.parseColor("#4ADE80");
    static final int GREEN_BG = Color.parseColor("#0F2B1E");
    static final int BLUE_BG = Color.parseColor("#13233F");
    static final int BLUE = Color.parseColor("#60A5FA");
    static final int BLUE_FILL = Color.parseColor("#1D4ED8");

    private Ui() {}

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams lpW(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    static LinearLayout.LayoutParams lpMargins(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(l, t, r, b);
        return p;
    }

    static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static GradientDrawable roundStroke(Context c, int fill, int stroke, float radiusDp, float strokeDp) {
        GradientDrawable g = round(c, fill, radiusDp);
        g.setStroke(Math.max(1, dp(c, strokeDp)), stroke);
        return g;
    }

    static Drawable ripple(Context c, int fill, int rippleColor, float radiusDp, int stroke, float strokeDp) {
        GradientDrawable base = roundStroke(c, fill, stroke, radiusDp, strokeDp);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), base, null);
    }

    static TextView tv(Context c, CharSequence text, float sp, int color, boolean medium) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.12f);
        if (medium) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        else t.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        return t;
    }

    static TextView bold(Context c, CharSequence text, float sp, int color) {
        TextView t = tv(c, text, sp, color, false);
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        return t;
    }

    static TextView label(Context c, String text, int color) {
        TextView t = tv(c, text, 11, color, true);
        t.setLetterSpacing(0.09f);
        t.setAllCaps(true);
        return t;
    }

    /** A TextView that behaves like a button, with a ripple and consistent styling. */
    static TextView button(Context c, String text, String style) {
        int fg = ON_ACCENT;
        if ("secondary".equals(style)) fg = NAVY;
        else if ("ghost".equals(style)) fg = TEAL_DARK;
        else if ("navy".equals(style) || "danger".equals(style)) fg = Color.WHITE;
        TextView b = tv(c, text, 15, fg, true);
        b.setGravity(Gravity.CENTER);
        b.setClickable(true);
        b.setFocusable(true);
        b.setMinHeight(dp(c, 46));
        b.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        b.setBackground(buttonBackground(c, style));
        return b;
    }

    static Drawable buttonBackground(Context c, String style) {
        if ("primary".equals(style)) return ripple(c, TEAL, 0x6614B8A6, 12, TEAL, 0);
        if ("navy".equals(style)) return ripple(c, BLUE_FILL, 0x55FFFFFF, 12, BLUE_FILL, 0);
        if ("danger".equals(style)) return ripple(c, RED_FILL, 0x55FFFFFF, 12, RED_FILL, 0);
        if ("secondary".equals(style)) return ripple(c, CARD, 0x3314B8A6, 12, LINE_2, 1);
        if ("ghost".equals(style)) {
            return ripple(c, Color.TRANSPARENT, 0x3314B8A6, 12, Color.TRANSPARENT, 0);
        }
        return ripple(c, TEAL, 0x6614B8A6, 12, TEAL, 0);
    }

    static void styleSecondaryButton(TextView b) {
        b.setTextColor(NAVY);
        b.setBackground(buttonBackground(b.getContext(), "secondary"));
    }

    static void stylePrimaryButton(TextView b) {
        b.setTextColor(ON_ACCENT);
        b.setBackground(buttonBackground(b.getContext(), "primary"));
    }

    static void styleDangerButton(TextView b) {
        b.setTextColor(Color.WHITE);
        b.setBackground(buttonBackground(b.getContext(), "danger"));
    }

    static EditText input(Context c, String hint, int inputType) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setTextSize(15);
        e.setTextColor(TEXT);
        e.setHintTextColor(HINT);
        e.setInputType(inputType);
        e.setSingleLine(true);
        e.setBackground(roundStroke(c, FIELD, LINE_2, 10, 1));
        e.setPadding(dp(c, 12), dp(c, 11), dp(c, 12), dp(c, 11));
        e.setSelectAllOnFocus(false);
        return e;
    }

    static EditText textInput(Context c, String hint) {
        return input(c, hint, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_NORMAL | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
    }

    static EditText nameInput(Context c, String hint) {
        return input(c, hint, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PERSON_NAME | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
    }

    static LinearLayout card(Context c, int paddingDp) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(c, paddingDp), dp(c, paddingDp), dp(c, paddingDp), dp(c, paddingDp));
        l.setBackground(roundStroke(c, CARD, LINE, 16, 1));
        l.setElevation(dp(c, 1));
        return l;
    }

    static LinearLayout notice(Context c, int bg, int stroke, int textColor, String text) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        l.setBackground(roundStroke(c, bg, stroke, 12, 1));
        TextView t = tv(c, text, 12.5f, textColor, false);
        l.addView(t, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return l;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 1)));
        p.topMargin = dp(c, 10);
        p.bottomMargin = dp(c, 10);
        v.setLayoutParams(p);
        return v;
    }

    static void openUrl(Context c, String url) {
        if (url == null) return;
        url = url.trim();
        if (!(url.startsWith("https://") || url.startsWith("http://"))) return;
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(c, "No browser is available to open this link.", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(c, "Couldn't open that link.", Toast.LENGTH_SHORT).show();
        }
    }

    static void toast(Context c, String msg) {
        Toast.makeText(c, msg, Toast.LENGTH_SHORT).show();
    }

    static String nowTime() {
        return new java.text.SimpleDateFormat("h:mm a", java.util.Locale.US).format(new java.util.Date());
    }

    static String today() {
        return new java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.US).format(new java.util.Date());
    }
}
