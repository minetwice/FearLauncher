package net.kdt.pojavlaunch.utils;

import net.kdt.pojavlaunch.Tools;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Puts Fear Client into an instance, matching the instance's own Minecraft version.
 *
 * <p>The mod is published one release tag per Minecraft version:
 *
 * <pre>
 *   https://github.com/minetwice/fear-client/releases/download/&lt;mc-version&gt;/fear-client.jar
 * </pre>
 *
 * <p>So the launcher does not need a table of versions to keep in step with anything. It reads the
 * version the instance already declares and asks for that tag. A version with no release yet
 * simply gets nothing - which is the correct outcome, and the reason this is written to fail
 * quietly rather than loudly: a missing renderer must never stop a game from starting.
 *
 * <p>Reinstalling is skipped when the jar is already there. The renderer is not something a player
 * toggles, so downloading it again on every launch would be a few hundred kilobytes per launch for
 * no change.
 */
public final class FearClientInstaller {
    private FearClientInstaller() {}

    private static final String BASE =
            "https://github.com/minetwice/fear-client/releases/download/";
    private static final String JAR_NAME = "fear-client.jar";

    /**
     * Install for the given Minecraft version, if a build exists.
     *
     * @param mcVersion the instance's Minecraft version, e.g. "1.21.11"
     * @param modsDir   the instance's mods directory
     * @return true if a jar is present afterwards
     */
    public static boolean install(String mcVersion, File modsDir) {
        if (mcVersion == null || mcVersion.isEmpty()) return false;

        File target = new File(modsDir, JAR_NAME);
        if (target.isFile() && target.length() > 1024) {
            return true;
        }

        String url = BASE + mcVersion + "/" + JAR_NAME;
        try {
            if (!modsDir.isDirectory() && !modsDir.mkdirs()) return false;

            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(DownloadUtils.CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(DownloadUtils.READ_TIMEOUT_MS);
            conn.setInstanceFollowRedirects(true);

            int code = conn.getResponseCode();
            if (code != 200) {
                // no release for this version yet, or the tag is not there - both are normal
                System.out.println("[FearClient] no build for " + mcVersion + " (HTTP " + code + ")");
                return false;
            }

            File tmp = new File(modsDir, JAR_NAME + ".part");
            try (InputStream in = conn.getInputStream();
                 FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            if (tmp.length() < 1024) {
                tmp.delete();
                return false;
            }
            if (target.exists() && !target.delete()) return false;
            if (!tmp.renameTo(target)) {
                tmp.delete();
                return false;
            }
            System.out.println("[FearClient] installed for " + mcVersion
                    + " (" + target.length() + " bytes)");
            return true;
        } catch (Throwable t) {
            System.out.println("[FearClient] install failed for " + mcVersion + ": " + t);
            return false;
        }
    }
}
