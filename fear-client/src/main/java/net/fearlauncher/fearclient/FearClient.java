package net.fearlauncher.fearclient;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fearlauncher.fearclient.renderer.FearRenderer;

/**
 * Fear Client: the rendering engine behind Fear Launcher.
 *
 * <p>Started as a skeleton on purpose. The renderer below is where the work is - chunk meshing,
 * batching, culling, lighting - and each of those arrives as its own piece rather than as a
 * half-finished whole. Until a piece is ready, the game renders with vanilla and nothing here
 * changes a frame.
 *
 * <p>The launcher ships this jar per Minecraft version and installs it into the instance, so a
 * player never has to pick a renderer or a mod: it is simply there.
 */
public class FearClient implements ClientModInitializer {
    public static final String MOD_ID = "fearclient";
    public static final Logger LOG = LoggerFactory.getLogger("FearClient");

    @Override
    public void onInitializeClient() {
        LOG.info("Fear Client {} loading", MOD_ID);
        FearRenderer.init();
    }
}
