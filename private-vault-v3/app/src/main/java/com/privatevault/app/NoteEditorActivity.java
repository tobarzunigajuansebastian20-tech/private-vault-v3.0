package com.privatevault.app;

import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.*;

/** Guarda solo: medio segundo después de escribir y siempre al salir. */
public class NoteEditorActivity extends PublicActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable saver = this::save;
    private NotesDb db;
    private NotesDb.Note note;
    private EditText title, body;
    private boolean deleted, changed;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        db = new NotesDb(this);
        long id = state != null ? state.getLong("id") : getIntent().getLongExtra("id", 0);
        note = id == 0 ? null : db.get(id);
        if (note == null) note = new NotesDb.Note();

        LinearLayout page = ui.column();
        LinearLayout bar = ui.row();
        bar.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(4));
        TextView back = ui.text("‹", 34, ui.text);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("Volver");
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        bar.addView(new android.view.View(this), new LinearLayout.LayoutParams(0, 1, 1));
        TextView more = ui.text("⋮", 26, ui.text);
        more.setGravity(Gravity.CENTER);
        more.setContentDescription("Más opciones");
        more.setOnClickListener(v -> menu());
        bar.addView(more, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        bar.addView(ui.button("Guardar", true, v -> saveAndClose()));
        page.addView(bar);

        title = ui.field("Título", false);
        title.setText(note.title);
        title.setTextSize(26);
        title.setTypeface(ui.font, android.graphics.Typeface.BOLD);
        title.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        title.setBackground(null);
        title.setPadding(ui.dp(22), ui.dp(10), ui.dp(22), ui.dp(10));
        body = ui.field("Empieza a escribir…", false);
        body.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        body.setGravity(Gravity.TOP);
        body.setTextSize(17);
        body.setBackground(null);
        body.setPadding(ui.dp(22), ui.dp(6), ui.dp(22), ui.dp(16));
        body.setText(note.body);
        page.addView(title);
        page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        ui.show(this, page);
        if (note.id == 0) body.requestFocus();

        TextWatcher watcher = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                changed = true;
                handler.removeCallbacks(saver);
                handler.postDelayed(saver, 500);
            }
        };
        title.addTextChangedListener(watcher);
        body.addTextChangedListener(watcher);
    }

    private void save() {
        if (deleted || !changed) return;
        note.title = title.getText().toString();
        note.body = body.getText().toString();
        if (note.id == 0 && note.title.isEmpty() && note.body.isEmpty()) return;
        db.save(note);
        changed = false;
    }

    private void saveAndClose() {
        if (title.length() == 0 && body.length() == 0) {
            Toast.makeText(this, "Escribe algo primero", Toast.LENGTH_SHORT).show();
            return;
        }
        changed = true;
        try {
            save();
        } catch (RuntimeException e) {
            Toast.makeText(this, "No se pudo guardar: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, "Nota guardada", Toast.LENGTH_SHORT).show();
        finish();
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(saver);
        save();
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        save();
        out.putLong("id", note.id);
    }

    private void menu() {
        String[] items = {note.pinned ? "Desfijar" : "Fijar arriba", "Mover a carpeta", "Eliminar"};
        new AlertDialog.Builder(this).setItems(items, (d, i) -> {
            if (i == 0) {
                note.pinned = !note.pinned;
                changed = true;
                save();
            } else if (i == 1) {
                EditText e = new EditText(this);
                e.setHint("Nombre de la carpeta (vacío: ninguna)");
                e.setText(note.folder);
                new AlertDialog.Builder(this).setTitle("Carpeta").setView(e)
                        .setPositiveButton("Guardar", (x, w) -> {
                            note.folder = e.getText().toString().trim();
                            changed = true;
                            save();
                        }).setNegativeButton("Cancelar", null).show();
            } else {
                new AlertDialog.Builder(this).setMessage("¿Eliminar esta nota?")
                        .setPositiveButton("Eliminar", (x, w) -> {
                            deleted = true;
                            if (note.id != 0) db.delete(note.id);
                            finish();
                        }).setNegativeButton("Cancelar", null).show();
            }
        }).show();
    }
}
