package dev.tawwar.helper;

import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;

import java.io.FileOutputStream;
import java.nio.ByteBuffer;

/** The hidden screen: a virtual display nobody sees, drawn into an ImageReader for screenshots. */
final class VD {
    static VirtualDisplay vd;
    static ImageReader ir;
    static HandlerThread ht;
    static int w, h, dpi;
    private static final Object lock = new Object();
    private static Image held;
    private static Bitmap lastBmp;
    static String flagsUsed = "";

    // VirtualDisplay flags (some are hidden constants)
    static final int PUBLIC = 1, PRESENTATION = 2, OWN_CONTENT_ONLY = 8, SUPPORTS_TOUCH = 1 << 6,
            ROTATES_WITH_CONTENT = 1 << 7, DESTROY_CONTENT_ON_REMOVAL = 1 << 8,
            SYSTEM_DECORATIONS = 1 << 9, TRUSTED = 1 << 10, OWN_DISPLAY_GROUP = 1 << 11,
            ALWAYS_UNLOCKED = 1 << 12, TOUCH_FEEDBACK_DISABLED = 1 << 13, OWN_FOCUS = 1 << 14;

    static int id() { return vd == null ? -1 : vd.getDisplay().getDisplayId(); }

    static synchronized int ensure(int width, int height, int density) throws Exception {
        if (vd != null) return id();
        w = width; h = height; dpi = density;
        ht = new HandlerThread("vd");
        ht.start();
        Handler hd = new Handler(ht.getLooper());
        ir = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3);
        ir.setOnImageAvailableListener(r -> {
            Image img;
            try { img = r.acquireLatestImage(); } catch (Throwable t) { return; }
            if (img == null) return;
            synchronized (lock) {
                if (held != null) held.close();
                held = img;
            }
        }, hd);
        int base = PUBLIC | PRESENTATION | OWN_CONTENT_ONLY | SUPPORTS_TOUCH | ROTATES_WITH_CONTENT | DESTROY_CONTENT_ON_REMOVAL;
        int[] tries;
        if (Build.VERSION.SDK_INT >= 34) {
            tries = new int[]{
                    base | TRUSTED | OWN_DISPLAY_GROUP | ALWAYS_UNLOCKED | TOUCH_FEEDBACK_DISABLED | OWN_FOCUS,
                    base | TRUSTED | OWN_DISPLAY_GROUP | OWN_FOCUS,
                    base | TRUSTED | OWN_FOCUS,
                    base};
        } else {
            tries = new int[]{base | TRUSTED | OWN_DISPLAY_GROUP | ALWAYS_UNLOCKED | TOUCH_FEEDBACK_DISABLED, base | TRUSTED, base};
        }
        DisplayManager dm = Ctx.displayManager();
        Throwable last = null;
        for (int f : tries) {
            try {
                vd = dm.createVirtualDisplay("tawwar", w, h, dpi, ir.getSurface(), f);
                if (vd != null) { flagsUsed = Integer.toHexString(f); break; }
            } catch (Throwable t) {
                last = t;
            }
        }
        if (vd == null) {
            ir.close(); ir = null;
            ht.quitSafely(); ht = null;
            throw new IllegalStateException("could not create hidden display: " + last);
        }
        return id();
    }

    static synchronized void close() {
        if (vd != null) { try { vd.release(); } catch (Throwable ignored) {} vd = null; }
        synchronized (lock) { if (held != null) { held.close(); held = null; } lastBmp = null; }
        if (ir != null) { try { ir.close(); } catch (Throwable ignored) {} ir = null; }
        if (ht != null) { ht.quitSafely(); ht = null; }
    }

    /** A screen that has just opened needs a moment for its first picture. */
    static void waitFrame(long ms) throws InterruptedException {
        long until = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < until) {
            synchronized (lock) { if (held != null || lastBmp != null) return; }
            Thread.sleep(100);
        }
    }

    /** Writes the latest frame of the hidden screen as a JPEG; returns {w,h}. */
    static int[] shot(String path, int maxW, int quality) throws Exception {
        Bitmap bmp;
        synchronized (lock) {
            if (held != null) {
                Image.Plane p = held.getPlanes()[0];
                ByteBuffer buf = p.getBuffer();
                int ps = p.getPixelStride(), rs = p.getRowStride();
                Bitmap wide = Bitmap.createBitmap(rs / ps, h, Bitmap.Config.ARGB_8888);
                buf.rewind();
                wide.copyPixelsFromBuffer(buf);
                lastBmp = (rs / ps == w) ? wide : Bitmap.createBitmap(wide, 0, 0, w, h);
            }
            bmp = lastBmp;
        }
        if (bmp == null) throw new IllegalStateException("the hidden screen is empty: launch an app on it first");
        Bitmap out = bmp;
        if (maxW > 0 && bmp.getWidth() > maxW) {
            out = Bitmap.createScaledBitmap(bmp, maxW, Math.round(bmp.getHeight() * (maxW / (float) bmp.getWidth())), true);
        }
        try (FileOutputStream fo = new FileOutputStream(path)) {
            out.compress(Bitmap.CompressFormat.JPEG, quality, fo);
        }
        return new int[]{out.getWidth(), out.getHeight()};
    }

    private VD() {}
}
