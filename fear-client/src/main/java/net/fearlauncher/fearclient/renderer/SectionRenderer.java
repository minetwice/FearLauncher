package net.fearlauncher.fearclient.renderer;

/**
 * Draws meshed sections.
 *
 * <p>This is the seam between the renderer's own logic and the game's graphics stack, and it is
 * deliberately an interface rather than a class. Everything above it - meshing, culling, the
 * queue, the budget - is finished and checked. What goes below it is the part that changes most
 * between Minecraft versions: 1.21 used one buffer API, 1.21.11 uses the GPU-buffer refactor, and
 * whatever 26.x uses is not written yet. Putting that behind an interface means a version is one
 * new implementation rather than a rewrite of the renderer.
 *
 * <p>The contract is small on purpose. Four calls: set up, upload one section, draw the visible
 * ones, tear down. Anything that needs more than that is doing the renderer's job in the wrong
 * place.
 */
public interface SectionRenderer extends AutoCloseable {

    /** Called once, on the render thread, before anything is uploaded. */
    void init();

    /**
     * Upload one section's mesh.
     *
     * <p>Replaces whatever was there. Called from the render thread, never from a worker.
     */
    void upload(int sectionX, int sectionY, int sectionZ, SectionMesh mesh);

    /** Drop one section's buffers, for a section that unloaded or was evicted. */
    void release(int sectionX, int sectionY, int sectionZ);

    /**
     * Draw one section.
     *
     * <p>The caller has already culled and sorted; this only issues the draw.
     */
    void draw(int sectionX, int sectionY, int sectionZ);

    /** Free everything. */
    @Override
    void close();

    /**
     * A renderer that draws nothing.
     *
     * <p>Used until a real implementation exists for the running version. It is not a stub for
     * its own sake: with this in place the whole pipeline can run against a real world - meshing
     * real sections, filling real queues, making real decisions - and be watched in the log,
     * without any chance of it breaking the screen. When the numbers look right, only this class
     * is replaced.
     */
    final class NoOp implements SectionRenderer {
        private int mUploads;

        @Override public void init() {}
        @Override public void upload(int x, int y, int z, SectionMesh mesh) { mUploads++; }
        @Override public void release(int x, int y, int z) {}
        @Override public void draw(int x, int y, int z) {}
        @Override public void close() {}

        public int uploads() { return mUploads; }
    }
}
