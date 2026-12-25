package com.privatevault.app;

import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.provider.MediaStore;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import com.privatevault.app.core.VaultStore;
import java.io.IOException;
import java.io.OutputStream;
import java.util.*;

public class VaultActivity extends VaultBaseActivity {
    private static final int PICK = 1, DELETE_ORIGINALS = 2, CREATE_BACKUP = 3, OPEN_BACKUP = 4;
    private static final String[] SORTS = {"Más recientes", "Más antiguos", "Nombre (A-Z)", "Más grandes"};

    private VaultStore.Catalog catalog = new VaultStore.Catalog();
    private final List<VaultStore.Item> visible = new ArrayList<>();
    private final Set<String> selected = new HashSet<>();
    private final Map<String, android.graphics.Bitmap> thumbs = new HashMap<>();
    private String album = "";
    private TextView title, status;
    private LinearLayout actions;
    private BaseAdapter adapter;
    private boolean exporting;
    private EditText search;
    private ProgressBar progress;
    private char[] backupPassword;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!ensureOpen()) return;
        LinearLayout page = ui.column();
        LinearLayout bar = ui.bar("Bóveda", v -> menu());
        title = (TextView) bar.getChildAt(0);
        title.setOnClickListener(v -> pickAlbum("Ver álbum", id -> {
            album = id;
            selected.clear();
            refresh();
        }));
        page.addView(bar);
        status = ui.text("", 13, ui.muted);
        status.setPadding(ui.dp(20), 0, ui.dp(20), ui.dp(6));
        page.addView(status);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setPadding(ui.dp(20), 0, ui.dp(20), 0);
        page.addView(progress);
        search = ui.field("🔍  Buscar por nombre", false);
        search.setSingleLine();
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            public void onTextChanged(CharSequence c, int a, int b, int d) {}
            public void afterTextChanged(android.text.Editable e) {
                selected.clear();
                refresh();
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.setMargins(ui.dp(16), 0, ui.dp(16), ui.dp(6));
        page.addView(search, sp);

        GridView grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(ui.dp(108));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(ui.dp(3));
        grid.setVerticalSpacing(ui.dp(3));
        adapter = new BaseAdapter() {
            public int getCount() { return visible.size(); }
            public Object getItem(int i) { return visible.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View reuse, ViewGroup parent) { return cell(visible.get(i), reuse); }
        };
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((g, v, i, id) -> {
            VaultStore.Item item = visible.get(i);
            if (selected.isEmpty()) {
                ViewerActivity.order.clear();
                for (VaultStore.Item shown : visible) ViewerActivity.order.add(shown.id);
                startActivity(new Intent(this, ViewerActivity.class).putExtra("id", item.id));
            } else toggle(item.id);
        });
        grid.setOnItemLongClickListener((g, v, i, id) -> {
            toggle(visible.get(i).id);
            return true;
        });
        page.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));

        actions = ui.row();
        actions.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
        page.addView(actions);
        ui.show(this, page);

        if (android.os.Build.VERSION.SDK_INT >= 33 && !Prefs.of(this).getBoolean("askedNotify", false)) {
            Prefs.of(this).edit().putBoolean("askedNotify", true).apply();
            Session.external = true;
            requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, 0);
        }
        int unseen = Prefs.of(this).getInt("unseen", 0);
        if (!Session.decoy && unseen > 0) {
            alert("Hubo " + unseen + " eventos de acceso desde la última vez. Míralos en ⋮ → Registro de accesos.");
            Prefs.of(this).edit().remove("unseen").apply();
        }
        try {
            int found = Work.running ? 0 : store().repair();
            if (found > 0) alert("Se recuperaron " + found + " archivos tras un cierre inesperado.");
        } catch (IOException e) {
            alert(e.getMessage() + ". No se ha modificado nada.");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        Work.listener = () -> {
            if (store() == null) return;
            if (Work.running) showProgress();
            else {
                thumbs.clear();
                refresh();
                showReport();
            }
        };
        refresh();
        showReport();
    }

    @Override
    protected void onPause() {
        Work.listener = null;
        super.onPause();
    }

    private void refresh() {
        if (store() == null) return;
        try {
            catalog = store().load();
        } catch (IOException e) {
            status.setText(e.getMessage());
            return;
        }
        String name = "Todos en la raíz";
        boolean found = album.isEmpty();
        for (VaultStore.Album a : catalog.albums) {
            if (a.id.equals(album)) {
                name = a.name;
                found = true;
            }
        }
        if (!found) album = "";
        title.setText((album.isEmpty() ? "Bóveda" : name) + " ▾");
        String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        visible.clear();
        if (query.isEmpty()) visible.addAll(catalog.in(album));
        else for (VaultStore.Item i : catalog.items) {
            if (i.name.toLowerCase(Locale.ROOT).contains(query)) visible.add(i);
        }
        int sort = Prefs.of(this).getInt("sort", 0);
        visible.sort((a, b) -> sort == 1 ? Long.compare(a.added, b.added)
                : sort == 2 ? a.name.compareToIgnoreCase(b.name)
                : sort == 3 ? Long.compare(b.size, a.size)
                : Long.compare(b.added, a.added));
        long free = new StatFs(getFilesDir().getPath()).getAvailableBytes();
        String usage = "Usado " + Formatter.formatShortFileSize(this, store().usedBytes())
                + " · Libre " + Formatter.formatShortFileSize(this, free);
        status.setText(visible.size() + " archivos · " + usage);
        showProgress();
        adapter.notifyDataSetChanged();
        buildActions();
    }

    private String vaultPath() {
        return Vaults.data(this, Session.decoy).getPath();
    }

    private void showProgress() {
        boolean mine = Work.running && Work.owner.equals(vaultPath());
        progress.setVisibility(mine ? View.VISIBLE : View.GONE);
        if (mine) {
            progress.setProgress(Work.percent);
            status.setText(Work.status);
        }
    }

    private void buildActions() {
        actions.removeAllViews();
        if (selected.isEmpty()) {
            add("Importar fotos y vídeos", true, v -> pickFiles(new String[] {"image/*", "video/*"}));
            add("Otro archivo", false, v -> pickFiles(new String[] {"*/*"}));
        } else {
            add("Mover (" + selected.size() + ")", false, v -> pickAlbum("Mover a", id -> {
                try {
                    store().move(selected, id);
                } catch (IOException e) {
                    alert(e.getMessage());
                }
                selected.clear();
                refresh();
            }));
            add("Restaurar", true, v -> export(new HashSet<>(selected)));
            add("Eliminar", false, v -> confirmDelete());
            add("✕", false, v -> {
                selected.clear();
                refresh();
            });
        }
    }

    private void add(String label, boolean primary, View.OnClickListener l) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2, 1);
        p.setMargins(ui.dp(4), 0, ui.dp(4), 0);
        actions.addView(ui.button(label, primary, l), p);
    }

    private View cell(VaultStore.Item item, View reuse) {
        FrameLayout f = reuse == null ? new FrameLayout(this) : (FrameLayout) reuse;
        f.removeAllViews();
        f.setLayoutParams(new AbsListView.LayoutParams(-1, ui.dp(116)));
        f.setBackgroundColor(ui.surface);
        android.graphics.Bitmap bitmap = thumbs.get(item.id);
        if (bitmap == null) {
            byte[] jpeg = store() == null ? null : store().thumbnail(item.id);
            if (jpeg != null) {
                bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
                if (thumbs.size() > 150) thumbs.clear();
                thumbs.put(item.id, bitmap);
            }
        }
        if (bitmap != null) {
            ImageView i = new ImageView(this);
            i.setScaleType(ImageView.ScaleType.CENTER_CROP);
            i.setImageBitmap(bitmap);
            f.addView(i, new FrameLayout.LayoutParams(-1, -1));
        } else {
            TextView t = ui.text(item.name, 12, ui.muted);
            t.setGravity(Gravity.CENTER);
            t.setPadding(ui.dp(6), 0, ui.dp(6), 0);
            f.addView(t, new FrameLayout.LayoutParams(-1, -1));
        }
        if (item.mime.startsWith("video/")) {
            f.addView(ui.text("▶", 28, 0xFFFFFFFF), new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        }
        if (selected.contains(item.id)) {
            TextView mark = ui.text("✓", 32, ui.accent);
            mark.setGravity(Gravity.CENTER);
            mark.setBackgroundColor(0xAA000000);
            f.addView(mark, new FrameLayout.LayoutParams(-1, -1));
        }
        f.setContentDescription(item.name);
        return f;
    }

    private void toggle(String id) {
        if (!selected.remove(id)) selected.add(id);
        adapter.notifyDataSetChanged();
        buildActions();
    }

    // ---------- importar y borrar originales ----------

    private void pickFiles(String[] types) {
        if (Work.running || exporting) return;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(types.length == 1 ? types[0] : "*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, types)
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        Session.external = true;
        startActivityForResult(i, PICK);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == DELETE_ORIGINALS) {
            if (result == RESULT_OK) Toast.makeText(this, "Originales eliminados", Toast.LENGTH_SHORT).show();
            return;
        }
        if (result != RESULT_OK || data == null) return;
        if (store() == null) {
            Toast.makeText(this, "La bóveda se bloqueó. No se ha hecho nada.", Toast.LENGTH_LONG).show();
            return;
        }
        Session.touch();
        List<Uri> uris = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) for (int i = 0; i < clip.getItemCount(); i++) uris.add(clip.getItemAt(i).getUri());
        else if (data.getData() != null) uris.add(data.getData());
        if (uris.isEmpty()) return;
        if (request == PICK) {
            Work.start(this, vaultPath(), uris, false, Jobs.importFiles(store(), uris, album));
        } else if (request == CREATE_BACKUP && backupPassword != null) {
            Work.start(this, vaultPath(), uris, true, Jobs.backup(store(), uris.get(0), backupPassword));
            backupPassword = null;
        } else if (request == OPEN_BACKUP) {
            Uri source = uris.get(0);
            askPassword("Contraseña de la copia", false, password -> {
                Work.start(this, vaultPath(), uris, false, Jobs.restore(store(), source, password));
                refresh();
            });
        }
        refresh();
    }

    private void showReport() {
        if (Work.report == null || isFinishing() || !Work.owner.equals(vaultPath())) return;
        String report = Work.report;
        List<Uri> originals = new ArrayList<>(Work.deletable);
        Work.report = null;
        Work.deletable.clear();
        AlertDialog.Builder b = new AlertDialog.Builder(this).setMessage(report);
        if (originals.isEmpty()) b.setPositiveButton("Aceptar", null);
        else b.setPositiveButton("Borrar originales de la galería", (d, w) -> deleteOriginals(originals))
                .setNegativeButton("Conservarlos", null);
        b.show();
    }

    // ---------- copia de seguridad ----------

    private interface Password {
        void of(char[] p);
    }

    private void askPassword(String heading, boolean twice, Password then) {
        LinearLayout box = ui.padded();
        EditText a = ui.field("Contraseña (mínimo " + AuthActivity.MIN_LENGTH + ")", true);
        EditText b = ui.field("Repítela", true);
        box.addView(a);
        if (twice) box.addView(b);
        box.setBackgroundColor(ui.bg);
        new AlertDialog.Builder(this).setTitle(heading).setView(box)
                .setPositiveButton("Continuar", (d, w) -> {
                    if (store() == null) return;
                    String p = a.getText().toString();
                    if (twice && (p.length() < AuthActivity.MIN_LENGTH || !p.equals(b.getText().toString()))) {
                        alert("La contraseña es demasiado corta o no coincide.");
                        return;
                    }
                    then.of(p.toCharArray());
                }).setNegativeButton("Cancelar", null).show();
    }

    private void startBackup() {
        if (Work.running) return;
        askPassword("Contraseña para la copia", true, password -> {
            backupPassword = password;
            String date = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
            Session.external = true;
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream")
                    .putExtra(Intent.EXTRA_TITLE, "copia-" + date + ".pvb"), CREATE_BACKUP);
        });
    }

    private void startRestore() {
        if (Work.running) return;
        Session.external = true;
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), OPEN_BACKUP);
    }

    // ---------- señuelo y registro ----------

    private void decoySettings() {
        boolean exists = Vaults.keys(this, true).exists();
        String text = "Es una segunda bóveda, vacía, con otra contraseña. Si alguien te obliga a abrir la "
                + "app, escribes esa y verá la bóveda señuelo. Puedes meterle archivos sin importancia.\n\n"
                + "Desactiva la huella: la huella siempre abre la bóveda real.";
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("Contraseña señuelo").setMessage(text)
                .setNegativeButton("Cerrar", null);
        if (exists) {
            b.setPositiveButton("Borrar señuelo", (d, w) -> {
                if (store() != null) Vaults.removeDecoy(this);
            });
        } else {
            b.setPositiveButton("Crear", (d, w) -> askPassword("Contraseña señuelo", true, this::createDecoy));
        }
        b.show();
    }

    private void createDecoy(char[] password) {
        new Thread(() -> {
            String result;
            try {
                boolean same = true;
                try {
                    Vaults.keys(this, false).unlock(password);
                } catch (Exception different) {
                    same = false;
                }
                if (same) result = "Debe ser distinta de tu contraseña real.";
                else {
                    Vaults.keys(this, true).create(password);
                    Biometrics.disable(this);
                    result = "Señuelo creado. La huella se ha desactivado.";
                }
            } catch (Exception e) {
                result = "No se pudo crear.";
            }
            Arrays.fill(password, '\0');
            String message = result;
            runOnUiThread(() -> alert(message));
        }).start();
    }

    private void accessLog() {
        String log = Prefs.of(this).getString("log", "");
        new AlertDialog.Builder(this).setTitle("Registro de accesos")
                .setMessage(log.isEmpty() ? "No hay intentos fallidos." : log)
                .setPositiveButton("Cerrar", null)
                .setNeutralButton("Borrar", (d, w) -> Prefs.of(this).edit().remove("log").remove("unseen").apply())
                .show();
    }

    /** Android muestra su propia confirmación antes de borrar nada. */
    private void deleteOriginals(List<Uri> originals) {
        try {
            PendingIntent p = MediaStore.createDeleteRequest(getContentResolver(), originals);
            Session.external = true;
            startIntentSenderForResult(p.getIntentSender(), DELETE_ORIGINALS, null, 0, 0, 0);
        } catch (Exception e) {
            alert("No se pudieron borrar. Siguen en tu galería.");
        }
    }

    // ---------- restaurar ----------

    private void export(Set<String> ids) {
        if (exporting || Work.running) return;
        exporting = true;
        status.setText("Restaurando…");
        VaultStore store = store();
        List<VaultStore.Item> items = new ArrayList<>();
        for (String id : ids) if (catalog.item(id) != null) items.add(catalog.item(id));
        ContentResolver r = getApplicationContext().getContentResolver();
        new Thread(() -> {
            int ok = 0;
            for (VaultStore.Item item : items) if (exportOne(r, store, item)) ok++;
            int done = ok;
            runOnUiThread(() -> {
                exporting = false;
                if (isDestroyed() || isFinishing()) return;
                selected.clear();
                refresh();
                alert("Restaurados " + done + " de " + items.size()
                        + ". Siguen también en la bóveda hasta que los elimines.");
            });
        }).start();
    }

    private static boolean exportOne(ContentResolver r, VaultStore store, VaultStore.Item item) {
        boolean image = item.mime.startsWith("image/"), video = item.mime.startsWith("video/");
        Uri base = image ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                : video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, item.name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, item.mime);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, (image ? Environment.DIRECTORY_PICTURES
                : video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_DOWNLOADS) + "/Restaurados");
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri target = null;
        try {
            target = r.insert(base, v);
            if (target == null) return false;
            try (OutputStream out = r.openOutputStream(target)) {
                if (out == null) throw new IOException();
                store.export(item, out);
            }
            ContentValues ready = new ContentValues();
            ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
            r.update(target, ready, null, null);
            return true;
        } catch (Exception e) {
            if (target != null) r.delete(target, null, null);
            return false;
        }
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
                .setMessage("¿Eliminar " + selected.size() + " archivos? No se puede deshacer.")
                .setPositiveButton("Eliminar", (d, w) -> {
                    if (store() == null) return;
                    try {
                        store().delete(selected);
                    } catch (IOException e) {
                        alert(e.getMessage());
                    }
                    selected.clear();
                    refresh();
                }).setNegativeButton("Cancelar", null).show();
    }

    // ---------- álbumes y ajustes ----------

    private interface Choice {
        void of(String albumId);
    }

    private void pickAlbum(String heading, Choice choice) {
        List<String> names = new ArrayList<>(), ids = new ArrayList<>();
        names.add("Raíz de la bóveda");
        ids.add("");
        for (VaultStore.Album a : catalog.albums) {
            names.add(a.name + " (" + catalog.in(a.id).size() + ")");
            ids.add(a.id);
        }
        new AlertDialog.Builder(this).setTitle(heading)
                .setItems(names.toArray(new String[0]), (d, i) -> {
                    if (store() != null) choice.of(ids.get(i));
                }).show();
    }

    private interface Text {
        void of(String s) throws IOException;
    }

    private void ask(String heading, Text then) {
        EditText e = new EditText(this);
        new AlertDialog.Builder(this).setTitle(heading).setView(e)
                .setPositiveButton("Guardar", (d, w) -> {
                    if (store() == null || e.getText().toString().trim().isEmpty()) return;
                    try {
                        then.of(e.getText().toString());
                    } catch (IOException x) {
                        alert(x.getMessage());
                    }
                    refresh();
                }).setNegativeButton("Cancelar", null).show();
    }

    private void menu() {
        List<String> items = new ArrayList<>(Arrays.asList("Nuevo álbum", "Seleccionar todo"));
        if (!album.isEmpty()) Collections.addAll(items, "Renombrar álbum", "Eliminar álbum");
        Collections.addAll(items, "Ordenar", "Crear copia de seguridad", "Restaurar copia",
                "Cambiar contraseña", "Bloqueo automático");
        // En la bóveda señuelo no se muestra nada que delate a la real.
        if (!Session.decoy) {
            Collections.addAll(items, "Contraseña señuelo", "Registro de accesos");
            if (Biometrics.enabled(this)) items.add("Desactivar biometría");
            else if (Biometrics.available(this)) items.add("Activar huella o rostro");
        }
        items.add("Bloquear ahora");
        String[] list = items.toArray(new String[0]);
        new AlertDialog.Builder(this).setItems(list, (d, i) -> {
            if (store() == null) return;
            switch (list[i]) {
                case "Nuevo álbum":
                    ask("Nuevo álbum", name -> album = store().createAlbum(name));
                    break;
                case "Seleccionar todo":
                    for (VaultStore.Item item : visible) selected.add(item.id);
                    refresh();
                    break;
                case "Renombrar álbum":
                    ask("Nuevo nombre", name -> store().renameAlbum(album, name));
                    break;
                case "Eliminar álbum":
                    try {
                        store().deleteAlbum(album);
                        alert("Álbum eliminado. Sus archivos están en la raíz.");
                    } catch (IOException e) {
                        alert(e.getMessage());
                    }
                    album = "";
                    refresh();
                    break;
                case "Ordenar":
                    new AlertDialog.Builder(this).setTitle("Ordenar por").setItems(SORTS, (x, n) -> {
                        Prefs.of(this).edit().putInt("sort", n).apply();
                        refresh();
                    }).show();
                    break;
                case "Crear copia de seguridad":
                    startBackup();
                    break;
                case "Restaurar copia":
                    startRestore();
                    break;
                case "Contraseña señuelo":
                    decoySettings();
                    break;
                case "Registro de accesos":
                    accessLog();
                    break;
                case "Cambiar contraseña":
                    changePassword();
                    break;
                case "Bloqueo automático":
                    int[] seconds = {30, 60, 300};
                    new AlertDialog.Builder(this).setTitle("Bloquear tras")
                            .setItems(new String[] {"30 segundos", "1 minuto", "5 minutos"},
                                    (x, n) -> Prefs.of(this).edit().putInt("lockSeconds", seconds[n]).apply())
                            .show();
                    break;
                case "Activar huella o rostro":
                    Session.external = true;
                    Biometrics.enable(this, Session.key(),
                            () -> {
                                Session.external = false;
                                Toast.makeText(this, "Biometría activada", Toast.LENGTH_SHORT).show();
                            });
                    break;
                case "Desactivar biometría":
                    Biometrics.disable(this);
                    break;
                default:
                    Session.lock();
                    finish();
            }
        }).show();
    }

    /** Pide la contraseña actual antes de permitir cambiarla. */
    private void changePassword() {
        EditText e = ui.field("Contraseña actual", true);
        e.setTextColor(0xFFFFFFFF);
        new AlertDialog.Builder(this).setTitle("Confirma quién eres").setView(e)
                .setPositiveButton("Continuar", (d, w) -> {
                    char[] p = e.getText().toString().toCharArray();
                    new Thread(() -> {
                        boolean right;
                        try {
                            Vaults.keys(this, Session.decoy).unlock(p);
                            right = true;
                        } catch (Exception x) {
                            right = false;
                        }
                        Arrays.fill(p, '\0');
                        boolean ok = right;
                        runOnUiThread(() -> {
                            if (store() == null || isFinishing()) return;
                            if (ok) startActivity(new Intent(this, AuthActivity.class).putExtra("change", true));
                            else alert("Contraseña incorrecta.");
                        });
                    }).start();
                }).setNegativeButton("Cancelar", null).show();
    }

    private void alert(String message) {
        if (!isFinishing()) {
            new AlertDialog.Builder(this).setMessage(message).setPositiveButton("Aceptar", null).show();
        }
    }
}
