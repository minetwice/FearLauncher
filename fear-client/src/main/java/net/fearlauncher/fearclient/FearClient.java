package net.fearlauncher.fearclient;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fearlauncher.fearclient.renderer.FearPipeline;
import net.fearlauncher.fearclient.renderer.RendererFactory;
import net.fearlauncher.fearclient.renderer.WorldBlockView;

/**
 * Fear Client: the rendering engine behind Fear Launcher.
 *
 * <p>No Fabric API dependency. The hooks that drive a frame come from mixins on the game's own
 * tick and render methods instead - one fewer thing to keep in step with a version, and one fewer
 * artifact the launcher has to ship alongside the mod.
 *
 * <p>The pipeline runs with a no-op renderer until a real one exists for the running version. In
 * that state it does everything except draw, so a launcher build that ships this jar cannot break
 * the screen.
 */
public class FearClient implements ClientModInitializer {
    public static final String MOD_ID = "fearclient";
    public static final Logger LOG = LoggerFactory.getLogger("FearClient");

    private static FearPipeline sPipeline;
    private static WorldBlockView sView;
    private static int sLogTimer;

    @Override
    public void onInitializeClient() {
        LOG.info("Fear Client loading");
        try {
            sPipeline = new FearPipeline(4096, 512, 2048);
            sView = new WorldBlockView();
            sPipeline.setRenderer(RendererFactory.create());
            sPipeline.init();
            LOG.info("renderer: {}", RendererFactory.gpuAvailable()
                    ? "gpu" : "no-op (not supported on this version)");
        } catch (Throwable t) {
            // a renderer that will not start must not take the game with it
            LOG.warn("pipeline unavailable, the game runs as it did", t);
            sPipeline = null;
        }
    }

    public static FearPipeline pipeline() { return sPipeline; }
    public static WorldBlockView view() { return sView; }
}
