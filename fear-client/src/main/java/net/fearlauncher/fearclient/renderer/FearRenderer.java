package net.fearlauncher.fearclient.renderer;

import net.fearlauncher.fearclient.FearClient;

/**
 * The renderer entry point.
 *
 * <p>What lives here, and what each piece has to do:
 *
 * <ul>
 *   <li>SectionMesh - one 16x16x16 chunk section turned into vertex data, built off-thread and
 *       uploaded on the render thread. Greedy merging of coplanar faces is where the triangle
 *       count actually drops.</li>
 *   <li>SectionRenderer - uploads those meshes, keeps them in GPU buffers, and draws only what
 *       survives culling.</li>
 *   <li>FrustumCuller - one test per section against the camera frustum. Cheap, and it removes
 *       most of what is behind the player.</li>
 *   <li>LightingModel - smooth lighting and ambient occlusion computed during meshing, so the
 *       fragment shader does not have to.</li>
 * </ul>
 *
 * <p>Each is a separate class because each can be finished and tested on its own. A renderer
 * that only does meshing is still faster than vanilla; one that does nothing is just vanilla.
 */
public final class FearRenderer {
    private FearRenderer() {}

    private static boolean sActive = false;

    public static void init() {
        FearClient.LOG.info("renderer entry point ready");
    }

    /** Whether the custom path is drawing. False until the first piece lands. */
    public static boolean isActive() {
        return sActive;
    }
}
