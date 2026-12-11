package net.fearlauncher.fearclient.renderer;

/**
 * Picks the renderer this version can actually run, and never fails to return one.
 *
 * <p>The GPU renderer is written against 1.21.11's API, which removed Tessellator and moved
 * geometry onto GpuBuffer and RenderPass. On anything older those classes do not exist, so the
 * class cannot even be linked - which is why the lookup is by name and every failure falls back
 * to the no-op instead of propagating.
 *
 * <p>The rule this enforces: a version that cannot run the renderer still runs the game. A
 * missing renderer draws nothing; it does not fail to load, and it does not take the launcher
 * with it.
 */
public final class RendererFactory {
    private RendererFactory() {}

    private static final String GPU_IMPL =
            "net.fearlauncher.fearclient.renderer.GpuSectionRenderer";

    public static SectionRenderer create() {
        try {
            Class<?> c = Class.forName(GPU_IMPL);
            Object o = c.getDeclaredConstructor().newInstance();
            if (o instanceof SectionRenderer) {
                return (SectionRenderer) o;
            }
        } catch (Throwable ignored) {
            // NoSuchMethod, NoClassDefFound, or the API this version does not have. All mean the
            // same thing here: this version gets the no-op.
        }
        return new SectionRenderer.NoOp();
    }

    /** Whether the GPU path is available on this version. For the log. */
    public static boolean gpuAvailable() {
        try {
            Class.forName(GPU_IMPL);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
