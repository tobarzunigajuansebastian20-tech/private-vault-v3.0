package com.privatevault.app;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.*;

/** Colores y vistas. La app pública usa las preferencias; la bóveda tiene identidad propia. */
final class Ui {
    static final String[] ACCENT_NAMES = {"Índigo", "Verde", "Naranja", "Rosa", "Azul", "Grafito"};
    static final int[] ACCENTS = {0xFF4F5BD5, 0xFF1E8E6A, 0xFFE8710A, 0xFFC2417A, 0xFF1976D2, 0xFF5F6673};
    static final String[] BACKGROUND_NAMES = {"Según el tema", "Crema", "Salvia", "Lavanda", "Azul noche", "Negro"};
    private static final int[] BACKGROUNDS = {0, 0xFFFAF4E8, 0xFFE8EFE7, 0xFFEFEBF7, 0xFF111A2B, 0xFF000000};

    final Context context;
    final int bg, surface, text, muted, accent, onAccent;
    final float radius;
    final Typeface font;
    final boolean dark, filled;

    private Ui(Context c, int bg, int accent, int shape, int font, boolean filled) {
        context = c;
        this.bg = bg;
        this.accent = accent;
        dark = Color.luminance(bg) < 0.25f;
        surface = blend(bg, dark ? Color.WHITE : Color.BLACK, dark ? 0.09f : 0.05f);
        text = dark ? 0xFFF2F3F7 : 0xFF17181C;
        muted = blend(text, bg, 0.38f);
        onAccent = Color.luminance(accent) > 0.35f ? Color.BLACK : Color.WHITE;
        radius = shape == 0 ? 100 : shape == 1 ? 18 : 3;
        this.font = font == 1 ? Typeface.SERIF : font == 2 ? Typeface.MONOSPACE : Typeface.SANS_SERIF;
        this.filled = filled;
    }

    static boolean isDark(Context c) {
        int t = Prefs.theme(c);
        if (t != 0) return t == 2;
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    static Ui publicStyle(Context c) {
        int chosen = BACKGROUNDS[Prefs.background(c)];
        int bg = chosen != 0 ? chosen : isDark(c) ? 0xFF121316 : 0xFFF8F8FA;
        return new Ui(c, bg, ACCENTS[Prefs.accent(c)], Prefs.shape(c), Prefs.font(c), Prefs.layout(c) == 0);
    }

    static Ui vault(Context c) {
        return new Ui(c, 0xFF0B1016, 0xFF3DDC97, 1, 0, true);
    }

    private static int blend(int a, int b, float t) {
        return Color.rgb(
                (int) (Color.red(a) * (1 - t) + Color.red(b) * t),
                (int) (Color.green(a) * (1 - t) + Color.green(b) * t),
                (int) (Color.blue(a) * (1 - t) + Color.blue(b) * t));
    }

    int dp(float v) {
        return Math.round(v * context.getResources().getDisplayMetrics().density);
    }

    /** Coloca la raíz respetando barras del sistema y teclado. */
    void show(Activity a, View root) {
        root.setBackgroundColor(bg);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.ime() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsets.CONSUMED;
        });
        a.setContentView(root);
        WindowInsetsController w = a.getWindow().getInsetsController();
        int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        if (w != null) w.setSystemBarsAppearance(dark ? 0 : light, light);
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(context);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(context);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout padded() {
        LinearLayout l = column();
        l.setPadding(dp(20), dp(12), dp(20), dp(24));
        return l;
    }

    ScrollView scroll(View child) {
        ScrollView s = new ScrollView(context);
        s.setFillViewport(true);
        s.addView(child);
        return s;
    }

    TextView text(CharSequence s, float sp, int color) {
        TextView t = new TextView(context);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(font);
        t.setPadding(0, dp(6), 0, dp(6));
        return t;
    }

    TextView heading(CharSequence s) {
        TextView t = text(s, 15, accent);
        t.setPadding(0, dp(20), 0, dp(8));
        return t;
    }

    private GradientDrawable shapeOf(int color, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        if (stroke != 0) d.setStroke(dp(1.5f), stroke);
        return d;
    }

    TextView button(CharSequence label, boolean primary, View.OnClickListener l) {
        TextView t = text(label, 16, primary ? (filled ? onAccent : accent) : text);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(48));
        t.setPadding(dp(18), dp(10), dp(18), dp(10));
        GradientDrawable d = filled
                ? shapeOf(primary ? accent : surface, 0)
                : shapeOf(Color.TRANSPARENT, primary ? accent : surface);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33888888), d, shapeOf(Color.WHITE, 0)));
        t.setOnClickListener(l);
        return t;
    }

    EditText field(String hint, boolean password) {
        EditText e = new EditText(context);
        e.setHint(hint);
        e.setTextColor(text);
        e.setHintTextColor(muted);
        e.setBackgroundTintList(ColorStateList.valueOf(accent));
        if (password) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        }
        e.setTypeface(font);
        return e;
    }

    /** Barra superior con menú de tres puntos opcional. */
    LinearLayout bar(String title, View.OnClickListener menu) {
        LinearLayout bar = row();
        bar.setPadding(dp(20), dp(6), dp(8), dp(6));
        TextView t = text(title, 22, text);
        bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (menu != null) {
            TextView more = text("⋮", 26, text);
            more.setGravity(Gravity.CENTER);
            more.setContentDescription("Más opciones");
            more.setOnClickListener(menu);
            bar.addView(more, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        return bar;
    }

    static LinearLayout.LayoutParams spaced(Ui ui) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = ui.dp(10);
        return p;
    }
}
