package net.kdt.pojavlaunch.utils;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import net.kdt.pojavlaunch.plugins.LibraryPlugin;

/**
 * FFmpeg for Blockbuster (BBS) video export.
 *
 * <p>The launcher does not ship an FFmpeg binary. On Android the only one that runs is the one from
 * the FFmpeg plugin app, and BBS shells out to it when it renders a video. Without it, exporting
 * fails at the last step with nothing useful in the log.
 */
public class FfmpegSetup {
    /** Where the plugin APK can be fetched. */
    public static final String PLUGIN_URL =
            "https://github.com/PojavLauncherTeam/PojavLauncher/releases";

    private static Boolean sCached;

    /** True when an FFmpeg plugin is installed and its library can be resolved. */
    public static boolean isInstalled(Context ctx) {
        if (sCached != null) return sCached;
        try {
            LibraryPlugin p = LibraryPlugin.discoverPlugin(ctx, LibraryPlugin.ID_FFMPEG_PLUGIN);
            if (p == null)
                p = LibraryPlugin.discoverPlugin(ctx, LibraryPlugin.ID_FFMPEG_PLUGIN_UPSTREAM);
            boolean ok = p != null && p.resolveAbsolutePath("libffmpeg.so") != null;
            sCached = ok;
            return ok;
        } catch (Throwable t) {
            sCached = false;
            return false;
        }
    }

    /** Opens the page the plugin can be downloaded from. */
    public static void openDownload(Context ctx) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(PLUGIN_URL));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable ignored) {}
    }
}
