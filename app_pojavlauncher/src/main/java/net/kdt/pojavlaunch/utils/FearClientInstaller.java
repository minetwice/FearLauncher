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


    /**
     * The directory the game actually runs in, found rather than assumed.
     *
     * <p>An instance's layout is not one shape. Some keep the game at the instance root, some under
     * a .minecraft beside it, and guessing wrong puts the mod somewhere nothing reads - which is
     * exactly what happened twice.
     *
     * <p>So the candidates are checked for something only a real game directory has: a logs folder
     * or an options.txt. Failing both, the one that exists is used, and failing that the instance
     * root - the launcher will create the mods folder there if it has to.
     */
    public static File findGameDir(File instanceDir) {
        if (instanceDir == null || !instanceDir.isDirectory()) return null;

        File[] candidates = {
                instanceDir,
                new File(instanceDir, ".minecraft"),
                new File(instanceDir, "minecraft")
        };

        for (File c : candidates) {
            if (new File(c, "options.txt").isFile()) return c;
        }
        for (File c : candidates) {
            if (new File(c, "logs").isDirectory()) return c;
        }
        for (File c : candidates) {
            if (new File(c, "mods").isDirectory()) return c;
        }
        /* Nothing to go on yet - a freshly imported modpack before its first launch. The launcher's
           instances keep the game at the instance root, with mods/ and resourcepacks/ beside it,
           so that is where a new mods folder belongs. Creating a .minecraft inside a modpack
           folder is how the launcher ended up writing into a directory the game never looks at. */
        return instanceDir;
    }

    private static String readStamp(File f) {
        try {
            if (!f.isFile()) return null;
            byte[] b = new byte[(int) Math.min(f.length(), 64)];
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                int n = in.read(b);
                return n <= 0 ? null : new String(b, 0, n, "UTF-8").trim();
            }
        } catch (Throwable t) {
            return null;
        }
    }

    private static void writeStamp(File f, String version) {
        try (java.io.FileWriter w = new java.io.FileWriter(f, false)) {
            w.write(version);
        } catch (Throwable ignored) {}
    }

    /**
     * The Minecraft version inside a Fabric instance's version id.
     *
     * <p>Fabric instances name themselves fabric-loader-&lt;loader&gt;-&lt;game&gt;, which is the string the
     * launcher already has to hand. Returns null for anything that is not Fabric - the mod is a
     * Fabric mod and there is no point putting it into a Forge or vanilla instance, where it would
     * simply be ignored or, worse, reported as an error.
     */
    public static String fabricGameVersion(String versionId) {
        if (versionId == null) return null;
        /* A modpack instance does not always carry the fabric-loader-<loader>-<game> shape the
           launcher builds for a plain Fabric install: some name themselves after the pack. So the
           shape is tried first, and failing that the version is taken as the trailing token that
           looks like a Minecraft version. */
        String prefix = "fabric-loader-";
        if (versionId.startsWith(prefix)) {
            String rest = versionId.substring(prefix.length());
            int dash = rest.indexOf('-');
            if (dash >= 0 && dash + 1 < rest.length()) {
                String game = rest.substring(dash + 1);
                if (looksLikeVersion(game)) return game;
            }
        }

        if (!versionId.toLowerCase(java.util.Locale.ROOT).contains("fabric")) return null;

        String[] parts = versionId.split("[-_/]");
        for (int i = parts.length - 1; i >= 0; i--) {
            if (looksLikeVersion(parts[i])) return parts[i];
        }
        return null;
    }

    /** A trailing token shaped like 1.21.11 or 26.3. */
    private static boolean looksLikeVersion(String s) {
        if (s == null || s.isEmpty()) return false;
        char c = s.charAt(0);
        if (c < '0' || c > '9') return false;
        if (s.indexOf('.') < 0) return false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (!Character.isDigit(ch) && ch != '.') return false;
        }
        return true;
    }

    /** How long to wait for a modpack's mods folder to appear before giving up. */
    private static final int MODS_WAIT_MS = 60_000;
    private static final int MODS_POLL_MS = 1_000;

    /**
     * Wait for the mods folder, then install.
     *
     * <p>An imported modpack unpacks its files over the seconds after it is selected, and the mods
     * folder is part of that unpack. Asking once, immediately, finds nothing and gives up - which
     * is the shape of a mod that "does not install". So this waits for the folder to exist, up to
     * a minute, and creates it only if the game directory itself is there.
     */
    public static boolean installWhenReady(String versionId, File gameDir) {
        if (gameDir == null) return false;
        File modsDir = new File(gameDir, "mods");
        long deadline = System.currentTimeMillis() + MODS_WAIT_MS;
        while (!modsDir.isDirectory() && System.currentTimeMillis() < deadline) {
            if (!gameDir.isDirectory()) {
                try { Thread.sleep(MODS_POLL_MS); } catch (InterruptedException e) { return false; }
                continue;
            }
            // the game directory is there; the mods folder may simply not have been created yet
            if (!modsDir.mkdirs() && !modsDir.isDirectory()) {
                try { Thread.sleep(MODS_POLL_MS); } catch (InterruptedException e) { return false; }
            }
        }
        return install(versionId, modsDir);
    }

    public static boolean install(String versionId, File modsDir) {
        String mcVersion = fabricGameVersion(versionId);
        if (mcVersion == null || mcVersion.isEmpty()) {
            System.out.println("[FearClient] not a Fabric instance: " + versionId);
            return false;
        }

        /* The jar is stamped with the version it was fetched for. If the instance has since been
           changed to a different Minecraft version, the stamp no longer matches and the jar is
           fetched again - otherwise a player who switches an instance from 1.21.11 to 26.3 would
           keep a renderer built for the wrong game, which is worse than having none. */
        File target = new File(modsDir, JAR_NAME);
        File stamp = new File(modsDir, JAR_NAME + ".version");
        String have = readStamp(stamp);
        if (target.isFile() && target.length() > 1024 && mcVersion.equals(have)) {
            return true;
        }
        if (target.isFile() && !mcVersion.equals(have)) {
            System.out.println("[FearClient] version changed " + have + " -> " + mcVersion);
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
            writeStamp(stamp, mcVersion);
            System.out.println("[FearClient] installed for " + mcVersion
                    + " (" + target.length() + " bytes)");
            return true;
        } catch (Throwable t) {
            System.out.println("[FearClient] install failed for " + mcVersion + ": " + t);
            return false;
        }
    }
}
