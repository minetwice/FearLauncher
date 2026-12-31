package net.kdt.pojavlaunch.utils.jre;

import static net.kdt.pojavlaunch.Tools.NATIVE_LIB_DIR;

import android.content.Context;
import android.os.Build;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;

import androidx.annotation.NonNull;

import net.kdt.pojavlaunch.AWTCanvasView;
import net.kdt.pojavlaunch.Architecture;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.multirt.MultiRTUtils;
import net.kdt.pojavlaunch.multirt.Runtime;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.utils.JREUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.ListIterator;
import java.util.Objects;
import java.util.TimeZone;

public class JavaRunner {

    private static boolean getCacioJavaArgs(List<String> javaArgList, boolean isJava8) {
        // Caciocavallo config AWT-enabled version
        javaArgList.add("-Djava.awt.headless=false");
        javaArgList.add("-Dcacio.managed.screensize=" + AWTCanvasView.AWT_CANVAS_WIDTH + "x" + AWTCanvasView.AWT_CANVAS_HEIGHT);
        javaArgList.add("-Dcacio.font.fontmanager=sun.awt.X11FontManager");
        javaArgList.add("-Dcacio.font.fontscaler=sun.font.FreetypeFontScaler");
        javaArgList.add("-Dswing.defaultlaf=javax.swing.plaf.metal.MetalLookAndFeel");
        if (isJava8) {
            javaArgList.add("-Dawt.toolkit=net.java.openjdk.cacio.ctc.CTCToolkit");
            javaArgList.add("-Djava.awt.graphicsenv=net.java.openjdk.cacio.ctc.CTCGraphicsEnvironment");
            StringBuilder cacioClasspath = createCacioClasspath();
            javaArgList.add(cacioClasspath.toString());
            return false;
        } else {
            File caciocavallo17AgentDir = new File(Tools.DIR_GAME_HOME, "caciocavallo17");
            File[] cacioJars = caciocavallo17AgentDir.listFiles((file, s) ->s.endsWith(".jar"));
            if(cacioJars == null || cacioJars.length < 1) {
                return false;
            }
            javaArgList.add("-javaagent:"+cacioJars[0].getAbsolutePath());
            javaArgList.add("-Dawt.toolkit=com.github.caciocavallosilano.cacio.ctc.CTCToolkit");
            javaArgList.add("-Djava.awt.graphicsenv=com.github.caciocavallosilano.cacio.ctc.CTCGraphicsEnvironment");

            javaArgList.add("--add-exports=java.desktop/java.awt=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.desktop/java.awt.peer=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.desktop/sun.awt.image=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.desktop/sun.java2d=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.desktop/java.awt.dnd.peer=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.desktop/sun.awt=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.desktop/sun.awt.event=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.desktop/sun.awt.datatransfer=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.desktop/sun.font=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.base/sun.security.action=ALL-UNNAMED");
            javaArgList.add("--add-opens=java.base/java.util=ALL-UNNAMED");
            javaArgList.add("--add-opens=java.desktop/java.awt=ALL-UNNAMED");
            javaArgList.add("--add-opens=java.desktop/sun.font=ALL-UNNAMED");
            javaArgList.add("--add-opens=java.desktop/sun.java2d=ALL-UNNAMED");
            javaArgList.add("--add-opens=java.base/java.lang.reflect=ALL-UNNAMED");
            return true;
        }
    }

    @NonNull
    private static StringBuilder createCacioClasspath() {
        StringBuilder cacioClasspath = new StringBuilder();
        cacioClasspath.append("-Xbootclasspath/p");
        File cacioDir = new File(Tools.DIR_GAME_HOME, "caciocavallo");
        File[] cacioFiles = cacioDir.listFiles();
        if (cacioFiles != null) {
            for (File file : cacioFiles) {
                if (file.getName().endsWith(".jar")) {
                    cacioClasspath.append(":").append(file.getAbsolutePath());
                }
            }
        }
        return cacioClasspath;
    }

    /**
     *  Gives an argument list filled with both the user args
     *  and the auto-generated ones (eg. the window resolution).
     * @return A list filled with args.
     */
    private static List<String> getJavaArgs(String runtimeHome, List<String> userArguments) {
        String resolvFile;
        resolvFile = new File(Tools.DIR_DATA,"resolv.conf").getAbsolutePath();

        userArguments.add(0, "-Xms"+LauncherPreferences.PREF_RAM_ALLOCATION+"M");
        userArguments.add(0, "-Xmx"+LauncherPreferences.PREF_RAM_ALLOCATION+"M");

        int cpus = Math.max(1, java.lang.Runtime.getRuntime().availableProcessors());
        int chunkThreads = Math.max(2, cpus - 1);

        /* Shenandoah and G1 cannot both be selected: the JVM exits with "Multiple garbage
           collectors selected" before Minecraft starts. When the caller already asked for
           Shenandoah, the G1 set below is not added at all. */
        if (!userArguments.contains("-XX:+UseShenandoahGC")) {
            // Advanced High-FPS Cotton-Smooth G1GC Tuning & Low-Latency Memory Management
            userArguments.add("-XX:+UseG1GC");
            // A 10 ms pause target makes G1 collect in small, frequent bursts - which is
            // exactly the wrong shape for a phone that spends its startup loading mods. 35 ms
            // is a tight-but-safe mobile target now that the young generation is sized below,
            // so collections are a touch shorter without turning into a stutter storm.
            userArguments.add("-XX:MaxGCPauseMillis=35");
            userArguments.add("-XX:InitiatingHeapOccupancyPercent=45");
            userArguments.add("-XX:G1ReservePercent=15");
            userArguments.add("-XX:+DisableExplicitGC");
            userArguments.add("-XX:+ParallelRefProcEnabled");
            // String deduplication is paid for on every collection and competes with the mod
            // loading it is supposed to make room for. Not worth it at this heap size.
            userArguments.add("-XX:+OptimizeStringConcat");
            userArguments.add("-XX:-UseBiasedLocking");
            userArguments.add("-XX:+UnlockExperimentalVMOptions");
            // Stop the JVM writing hsperfdata to disk: that periodic write is a known
            // source of multi-frame hitches while the game is running.
            userArguments.add("-XX:+PerfDisableSharedMem");
            // Size the young generation explicitly so short-lived per-frame garbage is
            // collected cheaply instead of being promoted into the old generation.
            userArguments.add("-XX:G1NewSizePercent=20");
            userArguments.add("-XX:G1MaxNewSizePercent=40");
            // Fewer, larger survivor spaces: short-lived frame garbage dies in the young
            // generation instead of being promoted on the way through.
            userArguments.add("-XX:SurvivorRatio=32");
            // A larger heap region cuts the number of regions G1 has to scan per collection.
            userArguments.add("-XX:G1HeapRegionSize=8M");
        }
        // Pre-fault the whole heap at startup so the OS never page-faults it mid-game.
        // This is the single biggest micro-stutter win, but it costs startup time and
        // real RAM, so it is gated on the device actually having enough memory.
        if (deviceHasEnoughRamForPreTouch()) {
            userArguments.add("-XX:+AlwaysPreTouch");
        }

        ArrayList<String> overridableArguments = new ArrayList<>(Arrays.asList(
                "-Djava.home=" + runtimeHome,
                "-Djava.io.tmpdir=" + Tools.DIR_CACHE.getAbsolutePath(),
                "-Djna.boot.library.path=" + NATIVE_LIB_DIR,
                "-Duser.home=" + Tools.DIR_GAME_HOME,
                "-Duser.language=" + System.getProperty("user.language"),
                "-Dos.name=Linux",
                "-Dos.version=Android-" + Build.VERSION.RELEASE,
                "-Dpojav.path.minecraft=" + Tools.DIR_GAME_NEW,
                "-Dpojav.path.private.account=" + Tools.DIR_ACCOUNT_NEW,
                "-Duser.timezone=" + TimeZone.getDefault().getID(),

                "-Djava.util.concurrent.ForkJoinPool.common.parallelism=" + cpus,
                "-Dnet.minecraft.client.render.chunk.ChunkBuilder.threads=" + chunkThreads,
                "-Dpojav.cpu.highperf=true",
                "-Dsun.rmi.dgc.client.gcInterval=3600000",
                "-Dsun.rmi.dgc.server.gcInterval=3600000",

                "-Dorg.lwjgl.vulkan.libname=libvulkan.so",
                "-Dorg.lwjgl.spvc.libname=spirv-cross-c-shared",
                "-Dorg.lwjgl.system.allocator=system",
                "-Dglfwstub.initEgl=false",
                "-Dext.net.resolvPath=" +resolvFile,
                "-Dlog4j2.formatMsgNoLookups=true",
                "-Dfml.earlyprogresswindow=false",
                "-Dloader.disable_forked_guis=true",
                "-Dsodium.checks.issue2561=false",
                "-Djdk.lang.Process.launchMechanism=FORK",
                "-Dorg.lwjgl.glfw.checkLibraries=false",
                "-Dorg.lwjgl.util.NoChecks=true",
                "-Dorg.lwjgl.opengl.caps=false",
                "-Dlwtgl.util.NoChecks=true",
                "-Dorg.lwjgl.glfw.libname=libglfw.so",
                "-Dorg.lwjgl.opengl.libname=libzink.so",
                "-Dtinyfiledialogs.disable=true"
        ));
        List<String> additionalArguments = new ArrayList<>();
        for(String arg : overridableArguments) {
            String strippedArg = arg.substring(0,arg.indexOf('='));
            boolean add = true;
            for(String uarg : userArguments) {
                if(uarg.startsWith(strippedArg)) {
                    add = false;
                    break;
                }
            }
            if(add)
                additionalArguments.add(arg);
            else
                Log.i("ArgProcessor","Arg skipped: "+arg);
        }

        //Add all the arguments
        userArguments.addAll(additionalArguments);
        return userArguments;
    }

    /**
     * FEARPATCH: whether the device has enough physical RAM to afford
     * {@code -XX:+AlwaysPreTouch}, which pre-faults the whole heap at startup and so
     * removes the mid-game page faults that show up as micro-stutter. Requires >= 6 GB
     * of total RAM; returns false (so the flag is skipped) when the memory size cannot
     * be read, so a probe failure can never hurt a launch.
     */
    private static boolean deviceHasEnoughRamForPreTouch() {
        try {
            Context context = net.kdt.pojavlaunch.lifecycle.ContextExecutor.getApplication();
            if (context == null) return false;
            android.app.ActivityManager activityManager = (android.app.ActivityManager)
                    context.getSystemService(Context.ACTIVITY_SERVICE);
            if (activityManager == null) return false;
            android.app.ActivityManager.MemoryInfo memoryInfo = new android.app.ActivityManager.MemoryInfo();
            activityManager.getMemoryInfo(memoryInfo);
            return memoryInfo.totalMem >= 6L * 1024L * 1024L * 1024L;
        } catch (Throwable t) {
            return false;
        }
    }

    private static File getVmPath(File runtimeHomeDir, String arch, String flavor) {
        if(arch != null) return new File(runtimeHomeDir, "lib/"+arch+"/"+flavor+"/libjvm.so");
        else return new File(runtimeHomeDir, "lib/"+flavor+"/libjvm.so");
    }

    private static File findVmForArch(File runtimeHomeDir, String arch) {
        File finalPath;
        if((finalPath = getVmPath(runtimeHomeDir, arch, "server")).exists()) return finalPath;
        if((finalPath = getVmPath(runtimeHomeDir, arch, "client")).exists()) return finalPath;
        return null;
    }

    public static File findVmPath(File runtimeHomeDir, String runtimeArch) {
        File finalPath;
        if((finalPath = findVmForArch(runtimeHomeDir, null)) != null) return finalPath;
        if (runtimeArch == null) return null;
        switch (runtimeArch) {
            case "i386": case "i486": case "i586":
                if((finalPath = findVmForArch(runtimeHomeDir, "i386")) != null) return finalPath;
                if((finalPath = findVmForArch(runtimeHomeDir, "i486")) != null) return finalPath;
                if((finalPath = findVmForArch(runtimeHomeDir, "i586")) != null) return finalPath;
                break;
            default:
                if((finalPath = findVmForArch(runtimeHomeDir, runtimeArch)) != null) return finalPath;
        }
        return null;
    }

    private static void relocateLdLibPath(File vmPath, List<String> extraDirs) {
        // Java directory layout:
        // .../server/libjvm.so
        // .../libjava.so
        // and so on. Hotspot itself relies on this we also rely on this.
        File vmDir = Objects.requireNonNull(vmPath.getParentFile());
        File libsDir = Objects.requireNonNull(vmDir.getParentFile());
        StringBuilder libPathBuilder =  new StringBuilder()
                .append(libsDir.getAbsolutePath()).append(":")
                .append(NATIVE_LIB_DIR).append(':')
                .append(vmDir.getAbsolutePath()).append(':')
                .append(new File(libsDir, "jli").getAbsolutePath());

        if(extraDirs != null) for(String path : extraDirs) {
            libPathBuilder.append(':').append(path);
        }

        String ldLibPath = libPathBuilder.toString();
        try {
            Os.setenv("LD_LIBRARY_PATH", ldLibPath, true);
        }catch (ErrnoException e) {
            throw new RuntimeException(e);
        }
        JREUtils.setLdLibraryPath(ldLibPath);
    }

    private static void setImmutableEnvVars(File jreHome) {
        try {
            Os.setenv("POJAV_NATIVEDIR", NATIVE_LIB_DIR, true);
            Os.setenv("JAVA_HOME", jreHome.getAbsolutePath(), true);
            Os.setenv("HOME", Tools.DIR_GAME_HOME, true);
            Os.setenv("TMPDIR", Tools.DIR_CACHE.getAbsolutePath(), true);
        }catch (ErrnoException e) {
            throw new RuntimeException(e);
        }
    }

    private static boolean preprocessUserArgs(List<String> args) {
        ListIterator<String> iterator = args.listIterator();
        boolean hasJavaAgent = false;
        while(iterator.hasNext()) {
            String arg = iterator.next();
            switch (arg) {
                case "-p":
                    arg = "--module-path";
                case "--add-reads":
                case "--add-exports":
                case "--add-opens":
                case "--add-modules":
                case "--limit-modules":
                case "--module-path":
                case "--patch-module":
                case "--upgrade-module-path":
                    iterator.remove();
                    String argValue = iterator.next();
                    iterator.remove();
                    iterator.add(arg+"="+argValue);
                    break;
                case "-d32":
                case "-d64":
                case "-Xint":
                case "-XX:+UseTransparentHugePages":
                case "-XX:+UseLargePagesInMetaspace":
                case "-XX:+UseLargePages":
                    iterator.remove();
                    break;
                default:
                    if(arg.startsWith("-Xms") || arg.startsWith("-Xmx") || arg.startsWith("-XX:ActiveProcessorCount")) iterator.remove();
                    if(!hasJavaAgent && arg.startsWith("-javaagent:")) hasJavaAgent = true;
            }
        }
        return hasJavaAgent;
    }

    private static void addx86SignalWorkaround(List<String> args) {
        if(Build.VERSION.SDK_INT != 23) return;
        if(Architecture.getDeviceArchitecture() != Architecture.ARCH_X86) return;
        // On Marshmallow x86, something related to signal handling is broken inside of ART/sigchain library
        // is broken, causing unclaimed signals to be sent into the sigchain. This drops the whole launcher into an abort.
        // Enabling -Xrs prevents the VM from sending those signals (
        args.add("-Xrs");
    }

    /**
     * Start the Java(tm) Virtual Machine.
     * @param runtime the Runtime that we're starting.
     * @param vmArgs the command line parameters for the virtual machine
     * @param classpathEntries the absolute path for each classpath entry
     * @param mainClass the application main class
     * @param applicationArgs the application arguments
     * @throws VMLoadException if an error occurred during VM loading
     */
    public static void startJvm(Runtime runtime, List<String> vmArgs, List<String> classpathEntries, String mainClass, List<String> applicationArgs) throws VMLoadException{
        File runtimeHomeDir = MultiRTUtils.getRuntimeHome(runtime.name);
        File vmPath = findVmPath(runtimeHomeDir, runtime.arch);
        if(vmPath == null) {
            throw new VMLoadException("Unable to find the Java VM", 0, -1);
        }

        boolean hasJavaAgent = preprocessUserArgs(vmArgs);
        List<String> runtimeArgs = new ArrayList<>();
        if(getCacioJavaArgs(runtimeArgs,runtime.javaVersion == 8)) hasJavaAgent = true;
        runtimeArgs.addAll(getJavaArgs(runtimeHomeDir.getAbsolutePath(), vmArgs));


        runtimeArgs.add("-XX:ActiveProcessorCount=" + java.lang.Runtime.getRuntime().availableProcessors());
        addx86SignalWorkaround(runtimeArgs);
        StringBuilder classpathBuilder = new StringBuilder().append("-Djava.class.path=");
        boolean first = true;
        for(String entry : classpathEntries) {
            if(first) first = false;
            else classpathBuilder.append(':');
            classpathBuilder.append(entry);
        }
        runtimeArgs.add(classpathBuilder.toString());

        //JREUtils.initializeHooks();

        setImmutableEnvVars(runtimeHomeDir);
        relocateLdLibPath(vmPath, null);

        startFearNativePerfWatcher();
        // FEARDIAG: when the JVM refuses to start, the launcher's own log is the only place
        // that can say why. The game's log does not exist yet, and there is no crash report,
        // because a refusal is clean - the VM declines and returns, it does not fall over.
        // So what it is about to be handed is written down first, and then the refusal.
        logJvmLaunch(vmPath, runtimeArgs);
        try {
            nativeLoadJVM(vmPath.getAbsolutePath(), runtimeArgs.toArray(new String[0]), mainClass, applicationArgs.toArray(new String[0]), hasJavaAgent);
        } catch (VMLoadException e) {
            net.kdt.pojavlaunch.Logger.appendToLog("[FearJVM] the JVM refused to start: " + e.getMessage());
            Throwable cause = e.getCause();
            if (cause != null) net.kdt.pojavlaunch.Logger.appendToLog("[FearJVM] caused by: " + cause);
            throw e;
        }
    }

    /**
     * FEARDIAG: records what a JVM launch depends on, so a refusal can be diagnosed from the
     * launcher's own log rather than from a screenshot.
     *
     * Only property NAMES are written, never values - one of them carries a key and another a
     * path list, and a diagnostic is not a place for those to end up. The two things that
     * actually decide whether a VM starts are written with their existence and size: the
     * libjvm.so it is pointed at, and every -javaagent: jar it is asked to load. A missing or
     * unreadable one is the classic reason a VM refuses, and either is visible here.
     */
    private static void logJvmLaunch(File vmPath, List<String> runtimeArgs) {
        try {
            net.kdt.pojavlaunch.Logger.appendToLog("[FearJVM] libjvm: " + vmPath.getAbsolutePath()
                    + " exists=" + vmPath.isFile()
                    + (vmPath.isFile() ? " size=" + vmPath.length() : ""));
            for (String arg : runtimeArgs) {
                if (arg.startsWith("-javaagent:")) {
                    String path = arg.substring("-javaagent:".length());
                    int eq = path.indexOf('=');
                    if (eq >= 0) path = path.substring(0, eq);
                    File jar = new File(path);
                    net.kdt.pojavlaunch.Logger.appendToLog("[FearJVM] javaagent: " + path
                            + " exists=" + jar.isFile()
                            + (jar.isFile() ? " size=" + jar.length() : ""));
                } else if (arg.startsWith("-D")) {
                    int eq = arg.indexOf('=');
                    net.kdt.pojavlaunch.Logger.appendToLog("[FearJVM] arg: " + (eq >= 0 ? arg.substring(0, eq) : arg));
                } else if (arg.startsWith("-X")) {
                    net.kdt.pojavlaunch.Logger.appendToLog("[FearJVM] arg: " + arg);
                }
            }
        } catch (Throwable ignored) {
            // A diagnostic must never be the reason a launch fails.
        }
    }

    /* FEARPATCH: the JVM is created in this same process, so a lightweight
     * daemon watcher can pin the game's hot threads onto the performance CPU
     * cluster as soon as they appear. Best-effort: never throws, never blocks
     * the game. */
    private static void startFearNativePerfWatcher() {
        Thread watcher = new Thread(() -> {
            try {
                JREUtils.nativeFearPerfStart();
                for (int i = 0; i < 120; i++) {
                    JREUtils.nativeFearPinGameThreads();
                    Thread.sleep(2000L);
                }
            } catch (Throwable ignored) {
                // Best-effort only: a failure here must never affect the game.
            }
        }, "FearPerfWatcher");
        watcher.setDaemon(true);
        watcher.setPriority(Thread.MIN_PRIORITY);
        watcher.start();
    }

    public static native boolean nativeLoadJVM(String vmPath, String[] javaArgs, String mainClass, String[] appArgs, boolean hasJavaAgents) throws VMLoadException;
    public static native void nativeSetupExit(Context context);
}
