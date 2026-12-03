package com.xoeris.android.app.musify.ximetrial;

import android.app.Activity;
import android.content.ContentUris;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Log;
import android.util.Size;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.nio.ByteBuffer;

import xime.interop.jni.graphics.Glass;
import xime.interop.jni.graphics.GlassConfig;
import xime.interop.jni.graphics.Upscaler;
import xime.interop.jni.graphics.XimeDevice;
import xime.interop.jni.graphics.XimeImage;

/** Runs NGPER and Glass from XIME on a piece of album art, inside Musify's process. */
public final class XimeTrialActivity extends Activity {
    private static final String TAG = "XimeTrial";
    private static final int SOURCE = 256, TARGET = 1024, RUNS = 20;

    private LinearLayout column;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(32, 96, 32, 96);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(column);
        setContentView(scroll);
        new Thread(this::run, "xime-trial").start();
    }

    private void say(String text) {
        Log.i(TAG, text);
        runOnUiThread(() -> {
            TextView view = new TextView(this);
            view.setText(text);
            view.setTextColor(Color.WHITE);
            column.addView(view);
        });
    }

    private void show(String title, Bitmap bitmap) {
        say(title);
        runOnUiThread(() -> {
            ImageView view = new ImageView(this);
            view.setImageBitmap(bitmap);
            view.setAdjustViewBounds(true);
            column.addView(view);
        });
    }

    private void run() {
        try {
            Bitmap art = artwork();
            show("Plain Android scaling " + SOURCE + " to " + TARGET,
                    Bitmap.createScaledBitmap(art, TARGET, TARGET, true));
            trial("OpenGL ES", XimeDevice.BACKEND_OPENGL_ES, art);
            trial("Vulkan", XimeDevice.BACKEND_VULKAN, art);
            say("DONE");
        } catch (Throwable error) { // a trial screen: report everything, including a missing native library
            Log.e(TAG, "FAILED", error);
            say("FAILED: " + error);
        }
    }

    private void trial(String name, int backend, Bitmap art) {
        EglContext egl = null;
        try {
            if (backend == XimeDevice.BACKEND_OPENGL_ES) egl = new EglContext();
            try (XimeDevice device = XimeDevice.create(backend)) {
                say(name + ": " + device.capabilities().deviceName + " | " + device.capabilities().apiVersion);
                XimeImage source = device.createImage(SOURCE, SOURCE, bytes(art));
                Upscaler upscaler = Upscaler.create(device, Upscaler.QUALITY_QUALITY);
                byte[] out = new byte[TARGET * TARGET * 4];
                XimeImage big = upscaler.process(source, TARGET, TARGET);
                device.readImage(big, out);
                long start = System.nanoTime();
                for (int i = 0; i < RUNS; i++) {
                    upscaler.resetHistory();
                    big = upscaler.process(source, TARGET, TARGET);
                    device.readImage(big, out);
                }
                say(String.format("%s: NGPER with read-back %.1f ms", name, (System.nanoTime() - start) / 1e6 / RUNS));
                show(name + ": NGPER Quality", bitmap(out, TARGET));

                GlassConfig config = new GlassConfig();
                config.iterations = 4;
                config.cornerRadius = 64;
                Glass glass = Glass.create(device, config);
                start = System.nanoTime();
                for (int i = 0; i < RUNS; i++) {
                    XimeImage target = device.createImage(TARGET, TARGET, out);
                    glass.composite(glass.blur(big), target);
                    if (i == RUNS - 1) {
                        byte[] frosted = new byte[out.length];
                        device.readImage(target, frosted);
                        say(String.format("%s: glass with upload %.1f ms", name,
                                (System.nanoTime() - start) / 1e6 / RUNS));
                        show(name + ": XIME glass", bitmap(frosted, TARGET));
                    }
                    device.destroyImage(target);
                }
            }
        } catch (RuntimeException error) {
            Log.e(TAG, name + " FAILED", error);
            say(name + " FAILED: " + error.getMessage());
        } finally {
            if (egl != null) egl.release();
        }
    }

    private static byte[] bytes(Bitmap bitmap) {
        ByteBuffer buffer = ByteBuffer.allocate(bitmap.getWidth() * bitmap.getHeight() * 4);
        bitmap.copyPixelsToBuffer(buffer);
        return buffer.array();
    }

    private static Bitmap bitmap(byte[] pixels, int size) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(pixels));
        return bitmap;
    }

    /** The first album art in the library; the app icon if there is none or no permission. */
    private Bitmap artwork() {
        if (Build.VERSION.SDK_INT >= 29) {
            Uri audio = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            try (Cursor cursor = getContentResolver().query(audio, new String[] {MediaStore.Audio.Media._ID},
                    null, null, null)) {
                for (int tries = 0; cursor != null && cursor.moveToNext() && tries < 50; tries++) {
                    try {
                        Bitmap art = getContentResolver().loadThumbnail(
                                ContentUris.withAppendedId(audio, cursor.getLong(0)), new Size(SOURCE, SOURCE), null);
                        say("Source: album art from your library");
                        Bitmap software = art.copy(Bitmap.Config.ARGB_8888, false);
                        return Bitmap.createScaledBitmap(software, SOURCE, SOURCE, true);
                    } catch (java.io.IOException noArtwork) {
                        // try the next track
                    }
                }
            } catch (SecurityException noPermission) {
                Log.i(TAG, "no media permission");
            }
        }
        say("Source: app icon (no album art available)");
        Bitmap bitmap = Bitmap.createBitmap(SOURCE, SOURCE, Bitmap.Config.ARGB_8888);
        Drawable icon = getApplicationInfo().loadIcon(getPackageManager());
        icon.setBounds(0, 0, SOURCE, SOURCE);
        icon.draw(new Canvas(bitmap));
        return bitmap;
    }

    /** An offscreen OpenGL ES context for the calling thread. */
    private static final class EglContext {
        private final EGLDisplay display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        private final EGLContext context;
        private final EGLSurface surface;

        EglContext() {
            int[] version = new int[2];
            EGL14.eglInitialize(display, version, 0, version, 1);
            int[] attributes = {EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_RENDERABLE_TYPE,
                    EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE};
            EGLConfig[] configs = new EGLConfig[1];
            int[] count = new int[1];
            if (!EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) || count[0] == 0)
                throw new IllegalStateException("no EGL config");
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                    new int[] {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
            surface = EGL14.eglCreatePbufferSurface(display, configs[0],
                    new int[] {EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
            if (!EGL14.eglMakeCurrent(display, surface, surface, context))
                throw new IllegalStateException("no EGL context");
        }

        // The display is shared with the app's own rendering, so it is not terminated.
        void release() {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            EGL14.eglDestroySurface(display, surface);
            EGL14.eglDestroyContext(display, context);
        }
    }
}
