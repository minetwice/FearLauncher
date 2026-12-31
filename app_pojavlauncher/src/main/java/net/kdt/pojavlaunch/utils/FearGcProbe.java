package net.kdt.pojavlaunch.utils;

import android.util.Log;

import net.kdt.pojavlaunch.multirt.MultiRTUtils;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/**
 * Asks the runtime on disk whether it can run with Shenandoah.
 *
 * <p>The JVM is not started as a child process here - it is loaded in-process through
 * libpojavexec - so there is no {@code java -version} to run. Shenandoah is compiled into the JVM
 * itself, though, so its name is in the library's string table whenever the build has it. Reading
 * the file costs a few milliseconds and answers the question without starting anything.
 *
 * <p>This matters because {@code -XX:+UseShenandoahGC} on a JVM that lacks the collector is not
 * ignored: the JVM refuses to start and the game never opens.
 */
public class FearGcProbe {
    private static final String TAG = "FearGcProbe";
    private static final byte[] NEEDLE = "Shenandoah".getBytes(StandardCharsets.US_ASCII);

    private static Boolean sCached;

    public static boolean supportsShenandoah(String runtimeName) {
        if (sCached != null) return sCached;
        try {
            File home = MultiRTUtils.getRuntimeHome(runtimeName);
            File lib = new File(home, "lib/server/libjvm.so");
            if (!lib.isFile()) lib = new File(home, "lib/aarch64/server/libjvm.so");
            if (!lib.isFile()) lib = new File(home, "lib/arm/server/libjvm.so");
            if (!lib.isFile()) {
                Log.i(TAG, "no libjvm.so under " + home + " - staying on G1");
                sCached = false;
                return false;
            }
            boolean found = contains(lib, NEEDLE);
            Log.i(TAG, "Shenandoah in " + lib.getName() + ": " + found);
            sCached = found;
            return found;
        } catch (Throwable t) {
            Log.w(TAG, "probe failed, staying on G1", t);
            sCached = false;
            return false;
        }
    }

    private static boolean contains(File f, byte[] needle) throws Exception {
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            long len = raf.length();
            byte[] buf = new byte[1 << 16];
            long pos = 0;
            int carry = 0;
            while (pos < len) {
                int n = raf.read(buf, carry, buf.length - carry);
                if (n <= 0) break;
                int total = carry + n;
                for (int i = 0; i + needle.length <= total; i++) {
                    boolean ok = true;
                    for (int j = 0; j < needle.length; j++) {
                        if (buf[i + j] != needle[j]) { ok = false; break; }
                    }
                    if (ok) return true;
                }
                carry = Math.min(needle.length - 1, total);
                System.arraycopy(buf, total - carry, buf, 0, carry);
                pos += n;
            }
        }
        return false;
    }
}
