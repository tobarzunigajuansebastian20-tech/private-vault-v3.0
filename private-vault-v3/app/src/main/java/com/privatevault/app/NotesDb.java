package com.privatevault.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;

/** Notas del entorno público (no son secretas; viven en la base de datos privada de la app). */
final class NotesDb extends SQLiteOpenHelper {
    static final class Note {
        long id, updated;
        String title = "", body = "", folder = "";
        boolean pinned;
    }

    NotesDb(Context c) {
        super(c, "notes.db", null, 1);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE notes(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, "
                + "body TEXT NOT NULL, folder TEXT NOT NULL, pinned INTEGER NOT NULL, updated INTEGER NOT NULL)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int from, int to) {}

    void save(Note n) {
        ContentValues v = new ContentValues();
        v.put("title", n.title);
        v.put("body", n.body);
        v.put("folder", n.folder);
        v.put("pinned", n.pinned ? 1 : 0);
        v.put("updated", System.currentTimeMillis());
        if (n.id == 0) n.id = getWritableDatabase().insertOrThrow("notes", null, v);
        else getWritableDatabase().update("notes", v, "id=?", new String[] {String.valueOf(n.id)});
    }

    void delete(long id) {
        getWritableDatabase().delete("notes", "id=?", new String[] {String.valueOf(id)});
    }

    Note get(long id) {
        List<Note> r = query("id=?", new String[] {String.valueOf(id)});
        return r.isEmpty() ? null : r.get(0);
    }

    List<Note> search(String text, String folder) {
        String like = "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        String where = "(title LIKE ? ESCAPE '\\' OR body LIKE ? ESCAPE '\\')";
        if (folder == null) return query(where, new String[] {like, like});
        return query(where + " AND folder=?", new String[] {like, like, folder});
    }

    List<String> folders() {
        List<String> r = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT DISTINCT folder FROM notes WHERE folder<>'' ORDER BY folder", null)) {
            while (c.moveToNext()) r.add(c.getString(0));
        }
        return r;
    }

    private List<Note> query(String where, String[] args) {
        List<Note> r = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("notes",
                new String[] {"id", "title", "body", "folder", "pinned", "updated"}, where, args, null, null,
                "pinned DESC, updated DESC")) {
            while (c.moveToNext()) {
                Note n = new Note();
                n.id = c.getLong(0);
                n.title = c.getString(1);
                n.body = c.getString(2);
                n.folder = c.getString(3);
                n.pinned = c.getInt(4) == 1;
                n.updated = c.getLong(5);
                r.add(n);
            }
        }
        return r;
    }
}
