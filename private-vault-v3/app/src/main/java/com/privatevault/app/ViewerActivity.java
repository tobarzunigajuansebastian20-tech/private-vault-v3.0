package com.privatevault.app;

import android.content.pm.ActivityInfo;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import com.privatevault.app.core.VaultStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Fotos y vídeos: deslizar para pasar, pellizcar para ampliar, pantalla completa. */
public class ViewerActivity extends VaultBaseActivity {
    /** Lo que se veía en la cuadrícula, en el mismo orden. */
    static final List<String> order = new ArrayList<>();

    private final android.os.Handler ticker = new android.os.Handler(android.os.Looper.getMainLooper());
    private MediaPlayer player;
    private Thumbnails.Source source;
    private LinearLayout header, controls;
    private FrameLayout stage;
    private TextView name, clock, toggle;
    private SeekBar seek;
    private SurfaceView surface;
    private ImageView image;
    private int index, videoWidth, videoHeight, resumeAt;
    private boolean full;
    private VaultStore.Item item;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!ensureOpen()) return;
        String id = state != null ? state.getString("id") : getIntent().getStringExtra("id");
        if (!order.contains(id)) {
            order.clear();
            order.add(id);
        }
        index = order.indexOf(id);

        LinearLayout page = ui.column();
        header = ui.bar("", null);
        name = (TextView) header.getChildAt(0);
        name.setTextSize(17);
        name.setSingleLine();
        page.addView(header);
        stage = new FrameLayout(this);
        page.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        controls = ui.column();
        controls.setPadding(ui.dp(12), 0, ui.dp(12), ui.dp(12));
        page.addView(controls);
        ui.show(this, page);
        listen();
        stage.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) v.post(this::fit);
        });
        show();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (item != null) out.putString("id", item.id);
    }

    private void show() {
        release();
        stage.removeAllViews();
        controls.removeAllViews();
        surface = null;
        image = null;
        videoWidth = videoHeight = resumeAt = 0;
        if (store() == null) {
            finish();
            return;
        }
        try {
            item = store().load().item(order.get(index));
        } catch (Exception e) {
            item = null;
        }
        if (item == null) {
            finish();
            return;
        }
        name.setText((index + 1) + "/" + order.size() + "  " + item.name);
        if (item.mime.startsWith("image/")) showImage(item);
        else if (item.mime.startsWith("video/")) showVideo(item);
        else message("Este tipo de archivo no se puede ver aquí. Restáuralo para abrirlo.");
    }

    private void move(int step) {
        int next = index + step;
        if (next < 0 || next >= order.size()) return;
        index = next;
        show();
    }

    private void message(String s) {
        TextView t = ui.text(s, 16, ui.muted);
        t.setGravity(Gravity.CENTER);
        stage.addView(t, new FrameLayout.LayoutParams(-1, -1));
    }

    /** Un solo lector de gestos para todo el visor. */
    private void listen() {
        ScaleGestureDetector pinch = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        if (image == null) return true;
                        float s = Math.max(1, Math.min(6, image.getScaleX() * d.getScaleFactor()));
                        image.setScaleX(s);
                        image.setScaleY(s);
                        if (s == 1) {
                            image.setTranslationX(0);
                            image.setTranslationY(0);
                        }
                        return true;
                    }
                });
        GestureDetector touch = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                setFull(!full);
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                if (image != null && image.getScaleX() > 1 && b.getPointerCount() == 1) {
                    image.setTranslationX(image.getTranslationX() - dx);
                    image.setTranslationY(image.getTranslationY() - dy);
                }
                return true;
            }

            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || (image != null && image.getScaleX() > 1)) return false;
                float dx = b.getX() - a.getX();
                if (Math.abs(dx) < ui.dp(60) || Math.abs(dx) < Math.abs(b.getY() - a.getY())) return false;
                move(dx < 0 ? 1 : -1);
                return true;
            }
        });
        stage.setOnTouchListener((v, e) -> {
            pinch.onTouchEvent(e);
            touch.onTouchEvent(e);
            return true;
        });
    }

    private void setFull(boolean on) {
        full = on;
        header.setVisibility(on ? View.GONE : View.VISIBLE);
        controls.setVisibility(on ? View.GONE : View.VISIBLE);
        WindowInsetsController w = getWindow().getInsetsController();
        if (w == null) return;
        if (on) {
            w.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            w.hide(WindowInsets.Type.systemBars());
        } else w.show(WindowInsets.Type.systemBars());
        // En vídeos horizontales la pantalla completa también gira.
        setRequestedOrientation(on && videoWidth > videoHeight
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
    }

    private void showImage(VaultStore.Item shown) {
        VaultStore store = store();
        new Thread(() -> {
            Drawable d;
            try {
                d = Thumbnails.image(store, shown, 2400);
            } catch (Exception | OutOfMemoryError e) {
                d = null;
            }
            Drawable result = d;
            runOnUiThread(() -> {
                // Puede que ya se haya deslizado a otra foto.
                if (isDestroyed() || isFinishing() || item != shown) return;
                if (result == null) {
                    message("No se pudo mostrar la imagen.");
                    return;
                }
                image = new ImageView(this);
                image.setImageDrawable(result);
                stage.addView(image, new FrameLayout.LayoutParams(-1, -1));
                if (result instanceof AnimatedImageDrawable) ((AnimatedImageDrawable) result).start();
            });
        }).start();
    }

    private void showVideo(VaultStore.Item shown) {
        surface = new SurfaceView(this);
        surface.setSecure(true);
        stage.addView(surface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        seek = new SeekBar(this);
        clock = ui.text("0:00 / 0:00", 13, ui.muted);
        clock.setGravity(Gravity.CENTER);
        controls.addView(seek);
        controls.addView(clock);
        LinearLayout buttons = ui.row();
        toggle = ui.button("Pausa", true, v -> {
            if (player == null) return;
            if (player.isPlaying()) player.pause();
            else player.start();
            toggle.setText(player.isPlaying() ? "Pausa" : "Reproducir");
        });
        control(buttons, ui.button("−10 s", false, v -> jump(-10_000)));
        control(buttons, toggle);
        control(buttons, ui.button("+10 s", false, v -> jump(10_000)));
        control(buttons, ui.button("⛶", false, v -> setFull(true)));
        controls.addView(buttons);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int value, boolean user) {
                if (user && player != null) player.seekTo(value, MediaPlayer.SEEK_CLOSEST);
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        surface.getHolder().addCallback(new SurfaceHolder.Callback() {
            public void surfaceCreated(SurfaceHolder holder) {
                if (item == shown) play(holder, shown);
            }
            public void surfaceChanged(SurfaceHolder h, int format, int width, int height) {}
            public void surfaceDestroyed(SurfaceHolder h) {
                if (item != shown) return;
                if (player != null) resumeAt = player.getCurrentPosition();
                release();
            }
        });
    }

    private void control(LinearLayout row, View button) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.setMargins(ui.dp(3), 0, ui.dp(3), 0);
        row.addView(button, p);
    }

    private void jump(int ms) {
        if (player == null) return;
        int to = Math.max(0, Math.min(player.getDuration(), player.getCurrentPosition() + ms));
        player.seekTo(to, MediaPlayer.SEEK_CLOSEST);
    }

    private void play(SurfaceHolder holder, VaultStore.Item shown) {
        try {
            release();
            if (store() == null) return;
            source = new Thumbnails.Source(store().open(shown.id));
            player = new MediaPlayer();
            player.setDataSource(source);
            player.setDisplay(holder);
            player.setOnPreparedListener(p -> {
                seek.setMax(p.getDuration());
                if (resumeAt > 0) p.seekTo(resumeAt);
                p.start();
                tick();
            });
            player.setOnVideoSizeChangedListener((p, w, h) -> {
                videoWidth = w;
                videoHeight = h;
                fit();
            });
            player.setOnCompletionListener(p -> toggle.setText("Reproducir"));
            player.setOnErrorListener((p, what, extra) -> {
                Toast.makeText(this, "No se pudo reproducir", Toast.LENGTH_LONG).show();
                return true;
            });
            player.prepareAsync();
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo abrir el vídeo", Toast.LENGTH_LONG).show();
        }
    }

    private void fit() {
        if (surface == null || videoWidth == 0 || videoHeight == 0) return;
        float k = Math.min((float) stage.getWidth() / videoWidth, (float) stage.getHeight() / videoHeight);
        surface.setLayoutParams(new FrameLayout.LayoutParams(
                Math.round(videoWidth * k), Math.round(videoHeight * k), Gravity.CENTER));
    }

    private static String time(int ms) {
        int s = ms / 1000;
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private void tick() {
        ticker.removeCallbacksAndMessages(null);
        ticker.post(new Runnable() {
            @Override
            public void run() {
                if (player == null) return;
                seek.setProgress(player.getCurrentPosition());
                clock.setText(time(player.getCurrentPosition()) + " / " + time(player.getDuration()));
                if (player.isPlaying()) Session.touch(); // ver un vídeo no es inactividad
                ticker.postDelayed(this, 500);
            }
        });
    }

    private void release() {
        ticker.removeCallbacksAndMessages(null);
        if (player != null) player.release();
        player = null;
        try {
            if (source != null) source.close();
        } catch (java.io.IOException ignored) {
            // ya cerrado
        }
        source = null;
    }

    @Override
    protected void onDestroy() {
        release();
        super.onDestroy();
    }
}
