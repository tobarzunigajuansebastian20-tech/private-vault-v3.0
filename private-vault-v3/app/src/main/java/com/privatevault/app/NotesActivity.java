package com.privatevault.app;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.widget.*;
import java.util.List;

public class NotesActivity extends PublicActivity {
    private static final int[] TINTS = {0xFFFFC83D, 0xFF4CAF8E, 0xFF6C7BFF, 0xFFFF7A90, 0xFF38B6E8};

    private NotesDb db;
    private LinearLayout chips, left, right;
    private TextView empty;
    private EditText search;
    private String folder; // null = todas

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        db = new NotesDb(this);
        FrameLayout root = new FrameLayout(this);
        LinearLayout page = ui.column();
        LinearLayout bar = ui.bar("Mis notas", this::showMenu);
        TextView heading = (TextView) bar.getChildAt(0);
        heading.setTextSize(30);
        heading.setTypeface(ui.font, Typeface.BOLD);
        page.addView(bar);

        LinearLayout body = ui.column();
        body.setPadding(ui.dp(14), ui.dp(4), ui.dp(14), ui.dp(96));
        search = ui.field("🔍  Buscar", false);
        search.setSingleLine();
        search.setBackground(rounded(ui.surface, 28));
        search.setPadding(ui.dp(20), ui.dp(13), ui.dp(20), ui.dp(13));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { refresh(); }
        });
        body.addView(search);

        chips = ui.row();
        HorizontalScrollView strip = new HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setPadding(0, ui.dp(10), 0, ui.dp(6));
        strip.addView(chips);
        body.addView(strip);

        empty = ui.text("", 16, ui.muted);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, ui.dp(64), 0, 0);
        body.addView(empty);

        LinearLayout columns = new LinearLayout(this);
        left = ui.column();
        right = ui.column();
        columns.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
        columns.addView(right, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(columns);
        page.addView(ui.scroll(body), new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));

        TextView add = new TextView(this);
        add.setText("+");
        add.setTextSize(32);
        add.setTextColor(ui.onAccent);
        add.setGravity(Gravity.CENTER);
        add.setBackground(rounded(ui.accent, 22));
        add.setElevation(ui.dp(8));
        add.setContentDescription("Nueva nota");
        add.setOnClickListener(v -> open(0));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ui.dp(64), ui.dp(64), Gravity.BOTTOM | Gravity.END);
        p.setMargins(0, 0, ui.dp(20), ui.dp(24));
        root.addView(add, p);
        ui.show(this, root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(ui.dp(radius));
        return d;
    }

    private void open(long id) {
        startActivity(new Intent(this, NoteEditorActivity.class).putExtra("id", id));
    }

    private void chip(String label, String value) {
        boolean on = value == null ? folder == null : value.equals(folder);
        TextView c = ui.text(label, 14, on ? ui.onAccent : ui.text);
        c.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
        c.setBackground(rounded(on ? ui.accent : ui.surface, 20));
        c.setOnClickListener(v -> {
            folder = value;
            refresh();
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.rightMargin = ui.dp(8);
        chips.addView(c, p);
    }

    private void refresh() {
        if (left == null) return;
        List<String> folders = db.folders();
        if (folder != null && !folders.contains(folder)) folder = null;
        chips.removeAllViews();
        chip("Todas", null);
        for (String f : folders) chip(f, f);

        List<NotesDb.Note> notes = db.search(search.getText().toString(), folder);
        empty.setText(notes.isEmpty() ? "📝\n\nSin notas todavía.\nToca + para crear una." : "");
        empty.setVisibility(notes.isEmpty() ? android.view.View.VISIBLE : android.view.View.GONE);
        left.removeAllViews();
        right.removeAllViews();
        for (int i = 0; i < notes.size(); i++) (i % 2 == 0 ? left : right).addView(card(notes.get(i)), margins());
    }

    private LinearLayout.LayoutParams margins() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(ui.dp(5), ui.dp(5), ui.dp(5), ui.dp(5));
        return p;
    }

    private LinearLayout card(NotesDb.Note n) {
        int tint = TINTS[(int) (n.id % TINTS.length)];
        float k = ui.dark ? 0.20f : 0.17f;
        int color = Color.rgb(
                (int) (Color.red(ui.bg) * (1 - k) + Color.red(tint) * k),
                (int) (Color.green(ui.bg) * (1 - k) + Color.green(tint) * k),
                (int) (Color.blue(ui.bg) * (1 - k) + Color.blue(tint) * k));
        LinearLayout card = ui.column();
        card.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        card.setBackground(rounded(color, 20));
        TextView title = ui.text((n.pinned ? "📌 " : "") + (n.title.isEmpty() ? "Sin título" : n.title), 17, ui.text);
        title.setTypeface(ui.font, Typeface.BOLD);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(title);
        if (!n.body.isEmpty()) {
            TextView preview = ui.text(n.body, 14, ui.text);
            preview.setMaxLines(6);
            preview.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(preview);
        }
        card.addView(ui.text(DateUtils.getRelativeTimeSpanString(n.updated), 12, ui.muted));
        card.setOnClickListener(v -> open(n.id));
        return card;
    }
}
