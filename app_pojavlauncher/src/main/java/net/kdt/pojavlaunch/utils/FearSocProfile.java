package net.kdt.pojavlaunch.utils;

import android.os.Build;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;

/**
 * A profile picked from the chip this device actually runs.
 *
 * <p>The launcher used to decide from the core count alone, which puts a 2019 mid-range
 * Snapdragon and a current flagship in the same bucket because both have eight cores. What
 * actually decides what Minecraft can do is the SoC: its GPU, its big cores and how much heat
 * it will take before it throttles.
 *
 * <p>Everything here is read-only and best-effort. An unknown chip falls to the balanced
 * profile, which is the set the launcher already shipped.
 */
public class FearSocProfile {
    private static final String TAG = "FearSocProfile";

    /** Render distance in chunks, the frame-rate cap and the shader cache size for one chip. */
    public static class Profile {
        public final String name;
        public final int renderDistance;
        public final int fpsCap;
        public final String shaderCache;
        public final boolean shenandoah;

        Profile(String name, int renderDistance, int fpsCap, String shaderCache, boolean shenandoah) {
            this.name = name;
            this.renderDistance = renderDistance;
            this.fpsCap = fpsCap;
            this.shaderCache = shaderCache;
            this.shenandoah = shenandoah;
        }
    }

    private static Profile sCached;

    /** The SoC name as the platform reports it, or "" when the platform does not say. */
    public static String socName() {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                String model = Build.SOC_MODEL;
                if (model != null && !model.isEmpty() && !model.equals(Build.UNKNOWN)) return model;
            }
        } catch (Throwable ignored) {}
        try {
            String hw = Build.HARDWARE;
            if (hw != null) return hw;
        } catch (Throwable ignored) {}
        return "";
    }

    public static Profile get() {
        if (sCached != null) return sCached;

        String soc = socName().toLowerCase();
        int cores = Runtime.getRuntime().availableProcessors();

        Profile p;
        if (soc.contains("8 elite") || soc.contains("8 gen 3") || soc.contains("8 gen 2")
                || soc.contains("9300") || soc.contains("9400") || soc.contains("8s gen 3")) {
            // Current flagships: plenty of GPU, but they throttle under sustained load.
            p = new Profile("flagship", 12, 120, "1G", true);
        } else if (soc.contains("8 gen 1") || soc.contains("888") || soc.contains("870")
                || soc.contains("7 gen") || soc.contains("860") || soc.contains("855")
                || soc.contains("9200") || soc.contains("8300") || soc.contains("8100")) {
            p = new Profile("high", 10, 90, "1G", true);
        } else if (soc.contains("720") || soc.contains("730") || soc.contains("695")
                || soc.contains("678") || soc.contains("680") || soc.contains("845")
                || soc.contains("g99") || soc.contains("g96") || soc.contains("g85")) {
            p = new Profile("mid", 8, 60, "512M", false);
        } else if (cores >= 8) {
            p = new Profile("balanced", 8, 60, "512M", false);
        } else {
            p = new Profile("low", 6, 60, "256M", false);
        }

        Log.i(TAG, "soc=\"" + soc + "\" cores=" + cores + " -> " + p.name
                + " (rd=" + p.renderDistance + ", cap=" + p.fpsCap + ")");
        sCached = p;
        return p;
    }

    /** Hottest readable thermal zone in degrees Celsius, or NaN when nothing can be read. */
    public static float hottestCelsius() {
        float hottest = Float.NaN;
        try {
            File dir = new File("/sys/class/thermal");
            File[] zones = dir.listFiles();
            if (zones == null) return Float.NaN;
            for (File z : zones) {
                if (!z.getName().startsWith("thermal_zone")) continue;
                File t = new File(z, "temp");
                if (!t.canRead()) continue;
                try (BufferedReader r = new BufferedReader(new FileReader(t))) {
                    String line = r.readLine();
                    if (line == null) continue;
                    float v = Float.parseFloat(line.trim());
                    if (v > 1000f) v /= 1000f;          // millidegrees
                    if (v < 1f || v > 150f) continue;
                    if (Float.isNaN(hottest) || v > hottest) hottest = v;
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return hottest;
    }

    /** True when the device is hot enough that a lower load is the better trade. */
    public static boolean isThrottling() {
        float t = hottestCelsius();
        return !Float.isNaN(t) && t >= 45f;
    }
}
