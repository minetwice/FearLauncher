package net.kdt.pojavlaunch.utils;

import android.util.Log;

/**
 * What to try next when a renderer does not come up.
 *
 * <p>Zink over Vulkan is the best renderer on this launcher and also the one most likely to fail on
 * an unknown phone: it needs a working Vulkan 1.1 driver and a Mesa build that matches the GPU.
 * FlameLauncher ships the same idea - Zink, then the vendor driver, then the universal one.
 *
 * <p>The chain here is: the chosen Zink renderer, then GL4ES, which turns desktop GL into OpenGL ES 2
 * and works on every Android GPU there is. GL4ES is last because it is the slowest and the one that
 * always works; being last is the point.
 */
public class FearRendererFallback {
    private static final String TAG = "FearRendererFallback";

    /** The renderer to try after {@code current} fails, or null when there is nothing left. */
    public static String next(String current) {
        if (current == null || current.isEmpty()) return null;
        String c = current.toLowerCase();

        if (c.contains("zink")) {
            // Zink is the one that fails on an unsupported Vulkan driver.
            Log.i(TAG, current + " did not start, falling back to gl4es");
            return "opengles2";
        }
        Log.i(TAG, current + " did not start, no fallback left");
        return null;
    }

    /** True when the renderer is a Zink one, which is the only family that needs a fallback. */
    public static boolean isZink(String renderer) {
        return renderer != null && renderer.toLowerCase().contains("zink");
    }
}
