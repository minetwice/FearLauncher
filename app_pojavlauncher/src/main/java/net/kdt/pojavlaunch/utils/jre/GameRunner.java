package net.kdt.pojavlaunch.utils.jre;

import android.content.Context;
import android.util.ArrayMap;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import net.kdt.pojavlaunch.Architecture;
import net.kdt.pojavlaunch.JMinecraftVersionList;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.authenticator.accounts.MinecraftAccount;
import net.kdt.pojavlaunch.instances.Instance;
import net.kdt.pojavlaunch.lifecycle.LifecycleAwareAlertDialog;
import net.kdt.pojavlaunch.multirt.MultiRTUtils;
import net.kdt.pojavlaunch.utils.MCOptionUtils;
import net.kdt.pojavlaunch.multirt.Runtime;
import net.kdt.pojavlaunch.plugins.LibraryPlugin;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.utils.DateUtils;
import net.kdt.pojavlaunch.utils.FileUtils;
import net.kdt.pojavlaunch.utils.GLInfoUtils;
import net.kdt.pojavlaunch.utils.GameOptionsUtils;
import net.kdt.pojavlaunch.utils.JREUtils;
import net.kdt.pojavlaunch.utils.JSONUtils;
import net.kdt.pojavlaunch.utils.OldVersionsUtils;
import net.kdt.pojavlaunch.utils.RendererCompatUtil;

import java.io.File;
import java.io.IOException;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

import com.fearlauncher.fear.R;

public class GameRunner {
    private static boolean hasSodium(File gameDir) {
        File modsDir = new File(gameDir, "mods");
        File[] mods = modsDir.listFiles(file -> file.isFile() && file.getName().endsWith(".jar"));
        if(mods == null) return false;
        for(File file : mods) {
            String name = file.getName();
            if(name.contains("sodium") || name.contains("embeddium") || name.contains("rubidium")) return true;
        }
        return false;
    }

    private static boolean hasAngelica(File gameDir) {
        File modsDir = new File(gameDir, "mods");
        File[] mods = modsDir.listFiles(file -> file.isFile() && file.getName().endsWith(".jar"));
        if(mods == null) return false;
        for(File file : mods) {
            if(file.getName().contains("angelica")) return true;
        }
        return false;
    }

    /**
     * FEARPATCH render engine: pick a renderer this GPU can actually run.
     * Turnip / Vulkan-Zink are Adreno-only, so on Mali (and any other
     * non-Adreno GPU) requesting them can only ever fail. In that case use the
     * Mali Zink path instead. LTW and the other renderers are left alone.
     */
    private static String pickRendererForDevice(String requested) {
        try {
            GLInfoUtils.GLInfo info = GLInfoUtils.getGlInfo();
            // A device that cannot do OpenGL ES 3 cannot run any of the Mesa/Zink or LTW
            // paths, whatever was requested. gl4es is the only one that will work there,
            // so send it straight to that instead of to a renderer that is certain to fail.
            if (JREUtils.getDetectedVersion() < 3) {
                Log.i("GameRunner", "FEARPATCH: OpenGL ES 2 device -> using opengles2 (gl4es) instead of " + requested);
                return "opengles2";
            }
            if (!info.isAdreno() && (requested == null
                    || requested.equals("turnip_zink")
                    || requested.equals("vulkan_zink"))) {
                Log.i("GameRunner", "FEARPATCH: non-Adreno GPU -> using holy_zink_kopper instead of " + requested);
                return "holy_zink_kopper";
            }
        } catch (Throwable t) {
            Log.w("GameRunner", "FEARPATCH: GPU detect failed, keeping " + requested, t);
        }
        return requested;
    }

    /**
     * FEARPATCH: resolve the absolute path of a "plugin:" renderer's
     * libmobileglues.so. The renderer picker stores plugin renderers as
     * "plugin:<packageId>", and the library itself lives in that plugin app's
     * native library directory. loadGraphicsLibrary has no Context, so it is
     * resolved here - where the launching Activity is available - and the
     * resolved path is passed down to it. Returns null when the renderer is not
     * a plugin, the plugin is not installed, or the library is missing; the
     * caller then falls back to the existing Turnip Zink behaviour.
     */
    private static String resolvePluginRendererPath(Context context, String rendererName) {
        if (rendererName == null || !rendererName.startsWith("plugin:")) return null;
        String pluginId = rendererName.substring("plugin:".length());
        LibraryPlugin plugin = LibraryPlugin.discoverPlugin(context, pluginId);
        if (plugin == null) {
            Log.w("GameRunner", "Renderer plugin " + pluginId + " is not installed");
            return null;
        }
        String libraryPath = plugin.resolveAbsolutePath("libmobileglues.so");
        if (!new File(libraryPath).exists()) {
            Log.w("GameRunner", "Renderer plugin " + pluginId + " has no libmobileglues.so at " + libraryPath);
            return null;
        }
        return libraryPath;
    }

    private static boolean affectedByRenderDistanceIssue(JMinecraftVersionList.Version version) throws ParseException {
        if(LauncherPreferences.PREF_USE_ANGLE) return false;
        GLInfoUtils.GLInfo info = GLInfoUtils.getGlInfo();
        return info.isAdreno() && info.glesMajorVersion >= 3 &&
                DateUtils.dateBefore(DateUtils.getOriginalReleaseDate(version), 2025, 2, 25);
    }

    private static boolean checkRenderDistance(JMinecraftVersionList.Version version, File gamedir) throws ParseException {
        if(!affectedByRenderDistanceIssue(version)) return false;
        if(hasSodium(gamedir)) return false;
        try { MCOptionUtils.load(); }catch (Exception e) { Log.e("Tools", "Failed to load config", e); }
        int renderDistance = GameOptionsUtils.parseIntDefault(MCOptionUtils.get("renderDistance"),12);
        return renderDistance > 7;
    }

    private static boolean isCompatContext(JMinecraftVersionList.Version version) throws Exception{
        return DateUtils.dateBefore(DateUtils.getOriginalReleaseDate(version), 2021, 3, 9);
    }

    private static boolean showDialog(AppCompatActivity activity, int message) throws InterruptedException {
        LifecycleAwareAlertDialog.DialogCreator dialogCreator = ((alertDialog, dialogBuilder) ->
                dialogBuilder.setMessage(activity.getString(message))
                        .setCancelable(false)
                        .setPositiveButton(android.R.string.ok, (d, w)->{}));
        return LifecycleAwareAlertDialog.haltOnDialog(activity.getLifecycle(), activity, dialogCreator);
    }

    public static void launchMinecraft(final AppCompatActivity activity, MinecraftAccount minecraftAccount,
                                       Instance instance, String versionId, File[] classpath, String rendererName) throws Throwable {
        int freeDeviceMemory = Tools.getFreeDeviceMemory(activity);
        int localeString;
        int freeAddressSpace = Architecture.is32BitsDevice() ? Tools.getMaxContinuousAddressSpaceSize() : -1;
        Log.i("MemStat", "Free RAM: " + freeDeviceMemory + " Addressable: " + freeAddressSpace);
        if(freeDeviceMemory > freeAddressSpace && freeAddressSpace != -1) {
            freeDeviceMemory = freeAddressSpace;
            localeString = R.string.address_memory_warning_msg;
        } else {
            localeString = R.string.memory_warning_msg;
        }

        if(LauncherPreferences.PREF_RAM_ALLOCATION > freeDeviceMemory) {
            int finalDeviceMemory = freeDeviceMemory;
            LifecycleAwareAlertDialog.DialogCreator dialogCreator = (dialog, builder) ->
                builder.setMessage(activity.getString(localeString, finalDeviceMemory, LauncherPreferences.PREF_RAM_ALLOCATION))
                        .setPositiveButton(android.R.string.ok, (d, w)->{});
            if(LifecycleAwareAlertDialog.haltOnDialog(activity.getLifecycle(), activity, dialogCreator)) {
                return;
            }
        }
        File gamedir = instance.getGameDirectory();
        JMinecraftVersionList.Version versionInfo = Tools.getVersionInfo(versionId);

        if(isCompatContext(versionInfo) && !hasAngelica(gamedir) && rendererName.equals("opengles3_ltw")) {
            // FEARPATCH: on a non-Adreno GPU this must not become Turnip.
            instance.renderer = rendererName = pickRendererForDevice("turnip_zink");
            instance.write();
        }

        RendererCompatUtil.releaseRenderersCache();

        boolean isLtw = rendererName.equals("opengles3_ltw") || rendererName.equals("turnip_zink") || rendererName.equals("panvk_zink");

        if(isLtw && checkRenderDistance(versionInfo, gamedir)) {
            if(showDialog(activity, R.string.ltw_render_distance_warning_msg)) return;
            try {
                MCOptionUtils.set("renderDistance", "7");
                MCOptionUtils.save();
            }catch (Exception e) {
                Log.e("Tools", "Failed to fix render distance setting", e);
            }
        }

        GameOptionsUtils.fixOptions(isLtw);

        if(isLtw && GLInfoUtils.getGlInfo().forcedMsaa) {
            if(showDialog(activity, R.string.ltw_4x_msaa_warning_msg)) return;
        }

        int requiredJavaVersion = 8;
        if(versionInfo.javaVersion != null) requiredJavaVersion = versionInfo.javaVersion.majorVersion;

        Runtime runtime = MultiRTUtils.forceReread(pickRuntime(instance, requiredJavaVersion));

        disableSplash(gamedir);

        List<String> launchArgs = getMinecraftClientArgs(minecraftAccount, versionInfo, gamedir);
        OldVersionsUtils.selectOpenGlVersion(versionInfo);

        ArrayList<String> launchClassPath = new ArrayList<>(classpath.length);
        for(File classpathEntry : classpath) {
            String entryPath = classpathEntry.getAbsolutePath();
            if(!classpathEntry.exists()) { Log.w("GameRunner", "Skipped classpath entry " + entryPath + " because it is missing"); }
            launchClassPath.add(entryPath);
        }
        launchClassPath.trimToSize();

        List<String> javaArgList = new ArrayList<>();

        if (versionInfo.logging != null && versionInfo.logging.client != null && versionInfo.logging.client.file != null) {
            String configFile = Tools.DIR_DATA + "/security/" + versionInfo.logging.client.file.id.replace("client", "log4j-rce-patch");
            if (!new File(configFile).exists()) { configFile = Tools.DIR_GAME_NEW + "/" + versionInfo.logging.client.file.id; }
            javaArgList.add("-Dlog4j.configurationFile=" + configFile);
        }

        File versionSpecificNativesDir = new File(Tools.DIR_CACHE, "natives/"+versionId);
        if(versionSpecificNativesDir.exists()) {
            String dirPath = versionSpecificNativesDir.getAbsolutePath();
            javaArgList.add("-Djava.library.path="+dirPath+":"+Tools.NATIVE_LIB_DIR);
            /* The launcher's own native directory holds libjnidispatch.so for this ABI. Without it
               JNA falls back to looking for com/sun/jna/linux-arm64/libjnidispatch.so on the
               classpath, which no desktop JNA jar carries, and the game dies in oshi/Udev. */
            javaArgList.add("-Djna.boot.library.path="+dirPath+":"+Tools.NATIVE_LIB_DIR);
            javaArgList.add("-Djna.library.path="+Tools.NATIVE_LIB_DIR);
        }

        File lwjglExtractDir = new File(Tools.DIR_CACHE, "lwjgl_native/"+versionId);
        FileUtils.ensureDirectory(lwjglExtractDir);
        javaArgList.add("-Dorg.lwjgl.system.SharedLibraryExtractPath="+lwjglExtractDir.getAbsolutePath());

        addAuthlibInjectorArgs(javaArgList, minecraftAccount, activity);
        javaArgList.addAll(getMinecraftJVMArgs(versionId));
        javaArgList.addAll(JREUtils.parseJavaArguments(instance.getLaunchArgs()));

        JREUtils.setEnviroimentForGame(activity, rendererName);
        JREUtils.chdir(instance.getGameDirectory().getAbsolutePath());

        String rendererLibrary = JREUtils.loadGraphicsLibrary(rendererName,
                resolvePluginRendererPath(activity, rendererName));
        if(rendererLibrary == null) {
            // FEARPATCH: fall back to a renderer this GPU can actually run,
            // not blindly to Turnip (which is Adreno-only).
            String fallback = pickRendererForDevice("turnip_zink");
            Log.i("GameRunner", "Renderer failed to load, falling back to " + fallback);
            rendererName = fallback;
            rendererLibrary = JREUtils.loadGraphicsLibrary(rendererName);
        }
        if (rendererLibrary == null) {
            // Last resort, and deliberately invisible to the user. gl4es turns desktop GL
            // into OpenGL ES 2, which every Android GPU can do. Without it, a phone that
            // can run neither the renderer the user picked nor the device-preferred one
            // has no way to start the game at all. Nobody selects this - it is only ever
            // reached after everything else has already failed, so every device keeps the
            // same renderer list and the same defaults, and simply still works.
            Log.i("GameRunner", "Renderer still failed to load, trying the universal GLES2 path");
            rendererName = "opengles2";
            rendererLibrary = JREUtils.loadGraphicsLibrary(rendererName);
        }
        if(rendererLibrary == null) {
            if(showDialog(activity, R.string.gr_err_renderer_load_Failed)) return;
            System.exit(0);
        }
        // FEARPATCH: LWJGL must be pointed at the library that actually exists.
        // For LTW that is libltw.so (the LTW wrapper), not a non-existent
        // libGL.so - the old hardcode made the game die in GL.create() with
        // "Failed to locate library: libGL.so".
        boolean isZinkRenderer = rendererName.equals("turnip_zink") || rendererName.equals("vulkan_zink")
                || rendererName.equals("holy_zink_kopper") || rendererName.equals("panvk_zink");
        // Fear Monster does not go through LWJGL's OpenGL at all - the engine renders to
        // Vulkan itself - so the GL library name must not be set on that path. It would
        // be set to the Vulkan loader, which is what loadGraphicsLibrary returns there,
        // and LWJGL would then try to open OpenGL from libvulkan.so and fail.
        if (!"fear_monster".equals(rendererName)) {
            javaArgList.add("-Dorg.lwjgl.opengl.libname=" + (isZinkRenderer ? "libmh_drive_vulkan_mesa.so" : rendererLibrary));
        }
        javaArgList.add("-Dorg.lwjgl.freetype.libname="+ Tools.NATIVE_LIB_DIR+"/libfreetype.so");
        /* FEAR: tell LWJGL which platform its natives are under.
           The JVM reports os.arch as aarch64 while the bundled natives live under linux/arm64, and
           LWJGL's own mapping does not bridge the two on this runtime:
             [LWJGL] Platform/architecture mismatch detected for module: org.lwjgl.opengl
             JVM platform: Linux aarch64
             Platform available on classpath: linux/arm64
           Setting the platform outright skips the guess. */
        /* FEAR: os.arch is what LWJGL actually reads.
           org.lwjgl.platform is not a property it consults - setting it changed nothing and the same
           mismatch came back. The JVM reports aarch64, the natives live under linux/arm64, and
           naming the arch outright is the one thing LWJGL does look at. */
        if ("aarch64".equals(System.getProperty("os.arch"))) {
            javaArgList.add("-Dos.arch=arm64");
        }
        /* GC tuned for a game loop rather than throughput: G1 with a short pause target, parallel
           reference processing, and explicit System.gc() ignored - a full collection triggered by a
           mod shows up as a stutter that costs more than the memory it frees. */
        /* Shenandoah when the runtime has it: a much shorter pause than G1 on a small heap, which
           is what the stutter in a busy chunk is. Only asked for after reading the library, because
           a JVM without it refuses to start rather than ignoring the flag. */
        /* Off: Shenandoah's pauses are short but it pays for them with more work per collection,
           and on a phone-sized heap that showed up as a lower, choppier frame rate than G1. G1 is
           the collector the launcher shipped and the one the tuning below is written for. */
        boolean shenandoah = false;
        if (shenandoah) {
            javaArgList.add("-XX:+UseShenandoahGC");
            javaArgList.add("-XX:+UseStringDeduplication");
        } else {
        javaArgList.add("-XX:+UseG1GC");
        javaArgList.add("-XX:MaxGCPauseMillis=20");
        javaArgList.add("-XX:+ParallelRefProcEnabled");
        javaArgList.add("-XX:+DisableExplicitGC");
        javaArgList.add("-XX:+AlwaysPreTouch");
        javaArgList.add("-XX:+UnlockExperimentalVMOptions");
        javaArgList.add("-XX:G1NewSizePercent=20");
        javaArgList.add("-XX:G1ReservePercent=20");
        javaArgList.add("-XX:G1HeapRegionSize=32M");
        javaArgList.add("-XX:+UseStringDeduplication");
        /* Minecraft reports the CPU as "Nx null" on some big.LITTLE phones and then sizes its own
           thread pools from a wrong core count. State the real one. */
        javaArgList.add("-XX:ActiveProcessorCount=" + java.lang.Runtime.getRuntime().availableProcessors());
        }

        javaArgList.add("-Dorg.lwjgl.util.NoChecks=true");
        javaArgList.add("-Dminecraft.narrator=false");

        /* Shenandoah and G1 cannot both be selected - the JVM refuses to start with "Multiple
           garbage collectors selected". JavaRunner adds the G1 set further up, so when Shenandoah
           is in the list the G1 entries come back out. */
        if (javaArgList.contains("-XX:+UseShenandoahGC")) {
            java.util.Iterator<String> it = javaArgList.iterator();
            while (it.hasNext()) {
                String a = it.next();
                if (a.equals("-XX:+UseG1GC")
                        || a.startsWith("-XX:MaxGCPauseMillis")
                        || a.startsWith("-XX:InitiatingHeapOccupancyPercent")
                        || a.startsWith("-XX:G1ReservePercent")
                        || a.startsWith("-XX:G1NewSizePercent")
                        || a.startsWith("-XX:G1HeapRegionSize")) {
                    it.remove();
                }
            }
        }

        activity.runOnUiThread(() -> Toast.makeText(activity, activity.getString(R.string.autoram_info_msg,LauncherPreferences.PREF_RAM_ALLOCATION), Toast.LENGTH_SHORT).show());
        Log.i("GameRunner", "Running with "+ launchArgs.toString());

        // Start recording the session just before the JVM comes up, so every sample
        // describes the game that is actually running.
        net.kdt.pojavlaunch.utils.LagWatch.start(activity, instance.getGameDirectory(), rendererName);
        // FearEngine decides the driver/renderer plan for this device and, once the game
        // is drawing, moves the render resolution to hold the frame rate near its target.
        net.kdt.pojavlaunch.engine.FearEngine.start(activity, instance.getGameDirectory(), rendererName);
        // Fear Monster is a separate engine, not a renderer: it decides per Minecraft
        // version whether a direct-Vulkan build exists. Off, or without a build for this
        // version, it does nothing and the renderer above runs exactly as it does today.
        net.kdt.pojavlaunch.engine.FearMonster.prepare(activity, instance.getGameDirectory(), versionId, rendererName);
        // Fear Monster injection. The engine is a mod at its core - it has to hook the
        // game's own classes - but the user never installs it: the launcher hands Fabric
        // the jar directly, so it loads like a built-in component and never appears in
        // the instance's mods folder. Nothing is added unless the engine is switched on
        // AND a build exists for this Minecraft version AND the direct-Vulkan path is
        // the one in use, so a session on any other renderer is byte-for-byte what it is
        // today.
        try {
            if (net.kdt.pojavlaunch.engine.FearMonster.shouldInject(versionId, rendererName)) {
                javaArgList.add("-Dfabric.addMods="
                        + net.kdt.pojavlaunch.engine.FearMonster.buildFor(versionId).getAbsolutePath());
            }
        } catch (Throwable t) {
            Log.w("GameRunner", "Fear Monster injection skipped", t);
        }

        // Discord presence: say what is being played while the game runs. Assembled here
        // because this is the one place that knows both the instance and the version. The
        // SDK wiring does the sending; the values come from FearPresence so the wording
        // lives in one place.
        try {
            // The instance's own name, so the status says which profile is being played
            // rather than just the Minecraft version. Both are passed: FearPresence falls
            // back to the version when an instance has no name.
            net.kdt.pojavlaunch.presence.FearPresence.setPlaying(instance.name, versionId);
        } catch (Throwable t) {
            Log.w("GameRunner", "Discord presence skipped", t);
        }
        // Fear Monster: hand the engine what it needs to come up on the Vulkan path.
        // Two things the launcher owns and the engine cannot get itself: a reachable
        // Vulkan device, and the window to build a VkSurfaceKHR from.
        //
        // Nothing here runs unless the renderer is fear_monster, and that cannot be
        // selected until an engine build ships, so this is inert today and becomes live
        // the moment the path is testable. Both steps are wrapped: a failure here leaves
        // the launch to carry on rather than taking it down.
        if (net.kdt.pojavlaunch.engine.FearMonster.RENDERER_ID.equals(rendererName)) {
            try {
                // The window accessor lives in pojavexec, which is already loaded.
                long window = JREUtils.nativeFearMonsterWindow();
                javaArgList.add("-Dfear.monster.window=" + window);
                Log.i("GameRunner", "Fear Monster: window handed to the engine (" + window + ")");
            } catch (Throwable t) {
                Log.w("GameRunner", "Fear Monster: window handoff failed", t);
            }
            try {
                // Loaded here rather than in a static initialiser on purpose: if the shim
                // is missing, only this path is affected, and only when it is actually
                // being used.
                System.loadLibrary("fearmonster_vk");
                boolean opened = JREUtils.nativeFearMonsterLoadVulkan(null);
                Log.i("GameRunner", "Fear Monster: Vulkan loader opened = " + opened);
            } catch (Throwable t) {
                Log.w("GameRunner", "Fear Monster: Vulkan loader could not be opened", t);
            }
        }
        // A hard crash kills the process outright, so nothing downstream can react to it.
        // Flag the launch now; MainActivity clears the flag on a clean exit, so a flag still
        // set on the next start means this run died - and the crash board can then name why.
        net.kdt.pojavlaunch.utils.FearCrashGuard.markLaunching(activity);
        try {
            JavaRunner.nativeSetupExit(activity);
            JavaRunner.startJvm(runtime, javaArgList, launchClassPath, versionInfo.mainClass, launchArgs);
        }catch (VMLoadException e) {
            LifecycleAwareAlertDialog.DialogCreator dialogCreator = (dialog, builder) ->
                builder.setMessage(e.toString(activity)).setPositiveButton(android.R.string.ok, (d, w)->{});
            if(LifecycleAwareAlertDialog.haltOnDialog(activity.getLifecycle(), activity, dialogCreator)) { return; }
        } finally {
            // The game has exited. Take the presence down with it rather than leaving it on
            // Discord until the process happens to die - a status that outlives the game is
            // worse than no status at all.
            try {
                net.kdt.pojavlaunch.presence.FearPresence.clear();
            } catch (Throwable ignored) { }
        }
        Tools.fullyExit();
    }

    private static void disableSplash(File dir) {
        File configDir = new File(dir, "config");
        if(FileUtils.ensureDirectorySilently(configDir)) {
            File forgeSplashFile = new File(dir, "config/splash.properties");
            String forgeSplashContent = "enabled=true";
            try {
                if (forgeSplashFile.exists()) { forgeSplashContent = Tools.read(forgeSplashFile.getAbsolutePath()); }
                if (forgeSplashContent.contains("enabled=true")) {
                    Tools.write(forgeSplashFile, forgeSplashContent.replace("enabled=true", "enabled=false"));
                }
            } catch (IOException e) { Log.w(Tools.APP_NAME, "Could not disable Forge 1.12.2 and below splash screen!", e); }
        } else { Log.w(Tools.APP_NAME, "Failed to create the configuration directory"); }
    }

    private static void addAuthlibInjectorArgs(List<String> javaArgList, MinecraftAccount minecraftAccount, android.content.Context context) {
        boolean useLocalServer = (minecraftAccount.authType == net.kdt.pojavlaunch.authenticator.AuthType.LOCAL) ||
                                 (minecraftAccount.authType == net.kdt.pojavlaunch.authenticator.AuthType.CRAFTYN_MC);
        if (useLocalServer) {
            File injectorJar = new File(Tools.DIR_DATA, "authlib-injector/authlib-injector.jar");
            if (!injectorJar.exists()) {
                try {
                    injectorJar.getParentFile().mkdirs();
                    try (java.io.InputStream in = context.getAssets().open("components/authlib-injector/authlib-injector.jar");
                         java.io.OutputStream out = new java.io.FileOutputStream(injectorJar)) {
                        byte[] buffer = new byte[1024]; int read;
                        while ((read = in.read(buffer)) != -1) { out.write(buffer, 0, read); }
                    }
                    Log.i("LocalSkinServer", "Successfully extracted authlib-injector.jar on-demand from assets.");
                } catch (Exception e) { Log.e("LocalSkinServer", "Failed to extract authlib-injector.jar on-demand.", e); }
            }
            if (injectorJar.exists()) {
                try {
                    // Resolve the skin and rewrite the pack first, so the server below
                    // is handed a path that is known to exist.
                    net.kdt.pojavlaunch.skins.FearSkinSync.prepareForLaunch(context, minecraftAccount);
                    net.kdt.pojavlaunch.skins.LocalSkinServer.getInstance().start(context, minecraftAccount);
                    javaArgList.add("-javaagent:" + injectorJar.getAbsolutePath() + "=http://127.0.0.1:25599/");
                    // Fetched here rather than left to the injector, so the game start does
                    // not depend on a request succeeding.
                    String prefetched = net.kdt.pojavlaunch.skins.LocalSkinServer
                            .getInstance().getPrefetchedMetadata();
                    if (prefetched != null) {
                        javaArgList.add("-Dauthlibinjector.yggdrasil.prefetched=" + prefetched);
                    }
                    Log.i("LocalSkinServer", "Successfully started and injected local skin server.");

                    // The launcher's own authlib transformer, alongside authlib-injector.
                    // It hands the profile names over to this server, which is what lets an
                    // offline-mode lookup be answered instead of refused.
                    File skinAgent = new File(Tools.DIR_DATA, "fear_skin_agent/fear-skin-agent.jar");
                    // Always re-extract: an earlier install left a copy behind, and
                    // extract-only-if-missing would keep running that stale jar.
                    {
                        try {
                            skinAgent.getParentFile().mkdirs();
                            try (java.io.InputStream in = context.getAssets().open(
                                        "components/fear-skin-agent/fear-skin-agent.jar");
                                 java.io.OutputStream out = new java.io.FileOutputStream(skinAgent)) {
                                byte[] buffer = new byte[8192];
                                int read;
                                while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
                            }
                        } catch (Exception e) {
                            Log.e("FearSkinAgent", "Could not extract the skin agent", e);
                        }
                    }
                    if (skinAgent.exists()) {
                        javaArgList.add("-javaagent:" + skinAgent.getAbsolutePath());
                        // FEAR: expose the agent's classes to the game classloader. Fabric's
                        // KnotClassLoader refuses to load classes from a plain -javaagent jar
                        // ("can't load class com.fear.skin.agent.FearSkinBridge ... as it hasn't
                        // been exposed to the game"), so the injected note() call crashed the
                        // game the first time a profile was looked up. Listing the jar as a
                        // system library lets Knot resolve it from the parent class loader.
                        javaArgList.add("-Dfabric.systemLibraries=" + skinAgent.getAbsolutePath());
                        Log.i("FearSkinAgent", "Installed the launcher's authlib transformer.");
                    }
                } catch (Exception e) { Log.e("LocalSkinServer", "Error starting/injecting local skin server.", e); }
            } else { Log.w("LocalSkinServer", "authlib-injector.jar is missing; skipping local skin server injection."); }
            return;
        }
        String injectorUrl = minecraftAccount.authType.injectorUrl;
        if (injectorUrl == null) { return; }
        File injectorJar = new File(Tools.DIR_DATA, "authlib-injector/authlib-injector.jar");
        if (!injectorJar.exists()) {
            try {
                injectorJar.getParentFile().mkdirs();
                try (java.io.InputStream in = context.getAssets().open("components/authlib-injector/authlib-injector.jar");
                     java.io.OutputStream out = new java.io.FileOutputStream(injectorJar)) {
                    byte[] buffer = new byte[1024]; int read;
                    while ((read = in.read(buffer)) != -1) { out.write(buffer, 0, read); }
                }
            } catch (Exception e) { Log.e("GameRunner", "Failed to extract authlib-injector", e); }
        }
        if (injectorJar.exists()) {
            javaArgList.add("-javaagent:" + injectorJar.getAbsolutePath() + "=" + injectorUrl);
        }
    }

    private static List<String> getMinecraftJVMArgs(String versionName) {
        JMinecraftVersionList.Version versionInfo = Tools.getVersionInfo(versionName, true);
        if (versionInfo.inheritsFrom == null || versionInfo.arguments == null || versionInfo.arguments.jvm == null) {
            return Collections.emptyList();
        }
        Map<String, String> varArgMap = new ArrayMap<>();
        varArgMap.put("classpath_separator", ":");
        varArgMap.put("library_directory", Tools.DIR_HOME_LIBRARY);
        varArgMap.put("version_name", versionInfo.id);
        varArgMap.put("natives_directory", Tools.NATIVE_LIB_DIR);
        List<String> minecraftArgs = new ArrayList<>();
        if (versionInfo.arguments != null) {
            for (Object arg : versionInfo.arguments.jvm) {
                if (arg instanceof String) { minecraftArgs.add((String) arg); }
            }
        }
        return JSONUtils.insertJSONValueList(minecraftArgs, varArgMap);
    }

    private static List<String> getMinecraftClientArgs(MinecraftAccount profile, JMinecraftVersionList.Version versionInfo, File gameDir) {
        String username = profile.username;
        String versionName = versionInfo.id;
        if (versionInfo.inheritsFrom != null) { versionName = versionInfo.inheritsFrom; }
        String userType = "mojang";
        try {
            Date creationDate = DateUtils.getOriginalReleaseDate(versionInfo);
            if(creationDate != null && !DateUtils.dateBefore(creationDate, 2022, 9, 26)) { userType = "msa"; }
        }catch (ParseException e) { Log.e("CheckForProfileKey", "Failed to determine profile creation date, using \"mojang\"", e); }

        Map<String, String> varArgMap = new ArrayMap<>();
        varArgMap.put("auth_session", profile.accessToken);
        varArgMap.put("auth_access_token", profile.accessToken);
        varArgMap.put("auth_player_name", username);
        varArgMap.put("auth_uuid", profile.profileId.replace("-", ""));
        varArgMap.put("auth_xuid", profile.xuid);
        varArgMap.put("assets_root", Tools.ASSETS_PATH);
        varArgMap.put("assets_index_name", versionInfo.assets);
        varArgMap.put("game_assets", Tools.ASSETS_PATH);
        varArgMap.put("game_directory", gameDir.getAbsolutePath());
        varArgMap.put("user_properties", "{}");
        varArgMap.put("user_type", userType);
        varArgMap.put("version_name", versionName);
        varArgMap.put("version_type", versionInfo.type);

        List<String> minecraftArgs = new ArrayList<>();
        if (versionInfo.arguments != null && versionInfo.arguments.game != null) {
            for (Object arg : versionInfo.arguments.game) {
                if (arg instanceof String) { minecraftArgs.add((String) arg); }
            }
        }
        if(versionInfo.minecraftArguments != null){ minecraftArgs.addAll(splitAndFilterEmpty(versionInfo.minecraftArguments)); }
        return JSONUtils.insertJSONValueList(minecraftArgs, varArgMap);
    }

    private static List<String> splitAndFilterEmpty(String argStr) {
        List<String> strList = new ArrayList<>();
        for (String arg : argStr.split(" ")) { if (!arg.isEmpty()) { strList.add(arg); } }
        return strList;
    }

    public static @NonNull String pickRuntime(Instance instance, int targetJavaVersion) {
        String runtime = Tools.getSelectedRuntime(instance);
        String profileRuntime = instance.selectedRuntime;
        Runtime pickedRuntime = MultiRTUtils.read(runtime);
        if(runtime == null || pickedRuntime.javaVersion == 0 || pickedRuntime.javaVersion < targetJavaVersion) {
            String preferredRuntime = MultiRTUtils.getNearestJreName(targetJavaVersion);
            if(preferredRuntime == null) throw new RuntimeException("Failed to autopick runtime!");
            if(profileRuntime != null) { instance.selectedRuntime = preferredRuntime; instance.maybeWrite(); }
            runtime = preferredRuntime;
        }
        return runtime;
    }
}
