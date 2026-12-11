package net.fearlauncher.fearclient;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fearlauncher.fearclient.renderer.FearPipeline;
import net.fearlauncher.fearclient.renderer.RendererFactory;
import net.fearlauncher.fearclient.renderer.SectionRenderer;
import net.fearlauncher.fearclient.renderer.WorldBlockView;

/**
 * Fear Client: the rendering engine behind Fear Launcher.
 *
 * <p>The pipeline runs with a no-op renderer until a real one exists for the running version. In
 * that state it does everything except draw: it plans sections, meshes them, fills the queue and
 * makes its culling decisions, and the counters are written to the log. That is deliberate - it
 * is how the numbers get checked against a real world before anything is allowed near the screen.
 *
 * <p>Nothing here changes a frame while the renderer is a no-op, so a launcher build that ships
 * this jar cannot break the game. When the real renderer lands, the only line that changes is the
 * one that installs it.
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

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level == null || client.player == null) return;
            ensurePipeline();

            // ask for the sections around the player, a ring at a time
            int px = (int) Math.floor(client.player.getX()) >> 4;
            int py = (int) Math.floor(client.player.getY()) >> 4;
            int pz = (int) Math.floor(client.player.getZ()) >> 4;
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        sPipeline.planner().request(px + dx, py + dy, pz + dz, px, py, pz);
                    }
                }
            }

            if (++sLogTimer >= 200) {
                sLogTimer = 0;
                LOG.info("stored {} queued {} dropped {} budget {}",
                        sPipeline.stored(), sPipeline.queued(),
                        sPipeline.dropped(), sPipeline.budget());
            }
        });

        WorldRenderEvents.AFTER_SETUP.register(context -> {
            if (sPipeline == null || sView == null) return;
            try {
                float[] m = new float[16];
                context.matrixStack().last().pose().get(m);
                Minecraft mc = Minecraft.getInstance();
                sPipeline.frame(sView, (float) mc.player.getX(), (float) mc.player.getY(),
                        (float) mc.player.getZ(), m, 4);
            } catch (Throwable t) {
                // a renderer that throws every frame is worse than one that draws nothing
                LOG.warn("frame failed, standing down", t);
                sPipeline.setRenderer(null);
            }
        });

        LOG.info("Fear Client ready (no-op renderer until a real one exists)");
    }

    private static void ensurePipeline() {
        if (sPipeline != null) return;
        sPipeline = new FearPipeline(4096, 512, 2048);
        sView = new WorldBlockView();
        sPipeline.setRenderer(RendererFactory.create());
        LOG.info("renderer: {}", RendererFactory.gpuAvailable() ? "gpu" : "no-op (not supported on this version)");
        sPipeline.init();
    }

    public static FearPipeline pipeline() { return sPipeline; }
}
