package net.fearlauncher.fearclient.renderer;

/**
 * Runs one frame of the renderer: plan, mesh, upload, cull, draw.
 *
 * <p>Everything this touches is already written and checked; this is where they meet. Keeping the
 * order in one place makes it possible to see what a frame actually does, and makes it obvious
 * which step a stall belongs to when one appears.
 *
 * <p>A frame, in order:
 *
 * <ol>
 *   <li>Ask the planner for the nearest section that needs a mesh, up to a small fixed number.
 *       Meshing is the expensive step, so it is capped per frame rather than run until the queue
 *       is empty.</li>
 *   <li>Take the budget the scheduler allows and upload that many finished meshes. The budget
 *       reacts to frame time, which is what keeps a burst of uploads from becoming a spike.</li>
 *   <li>Build the frustum from the camera and draw the sections that survive it, nearest
 *       first.</li>
 * </ol>
 *
 * <p>Nothing here talks to the game directly. The mesher is fed a BlockView, the renderer is a
 * SectionRenderer, and both are passed in. That is what lets the whole loop be driven against a
 * fake world and a no-op renderer, and counted.
 */
public final class FearPipeline {

    /** Meshing is capped per frame; it is the step that can actually take milliseconds. */
    private static final int MAX_MESH_PER_FRAME = 4;

    private final GreedyMesher mMesher = new GreedyMesher();
    private final FrustumCuller mCuller = new FrustumCuller();
    private final MeshQueue mQueue;
    private final SectionStore mStore;
    private final RemeshPlanner mPlanner;
    private final UploadScheduler mScheduler = new UploadScheduler();

    private SectionRenderer mRenderer = new SectionRenderer.NoOp();
    private final SectionMesh mScratch = new SectionMesh();

    private long mFrameStart;
    private int mUploadedThisFrame;
    private int mMeshedThisFrame;

    public FearPipeline(int storeCapacity, int queueCapacity, int planCapacity) {
        mStore = new SectionStore(storeCapacity);
        mQueue = new MeshQueue(queueCapacity);
        mPlanner = new RemeshPlanner(planCapacity);
    }

    public void setRenderer(SectionRenderer r) {
        mRenderer = r != null ? r : new SectionRenderer.NoOp();
    }

    public void init() {
        mRenderer.init();
    }

    /**
     * Run one frame.
     *
     * @param view      the world, positioned at the section being meshed
     * @param camX      camera position in blocks
     * @param viewProj  16 floats, column-major
     * @param meshTarget how many sections to mesh this frame
     */
    public void frame(BlockView view, float camX, float camY, float camZ,
                      float[] viewProj, int meshTarget) {
        long now = System.nanoTime();
        if (mFrameStart != 0) mScheduler.observeFrame(now - mFrameStart);
        mFrameStart = now;
        mUploadedThisFrame = 0;
        mMeshedThisFrame = 0;

        // 1. mesh the nearest few that need it
        int toMesh = Math.min(MAX_MESH_PER_FRAME, Math.max(0, meshTarget));
        for (int i = 0; i < toMesh; i++) {
            RemeshPlanner.Job job = mPlanner.poll();
            if (job == null) break;

            view.setSection(job.x, job.y, job.z);
            mMesher.mesh(view, job.x << 4, job.y << 4, job.z << 4, mScratch);

            SectionMesh copy = new SectionMesh();
            copy.addFrom(mScratch);
            mStore.put(job.x, job.y, job.z, copy);
            mQueue.offer(new MeshQueue.Entry(job.x, job.y, job.z, copy));
            mMeshedThisFrame++;
        }

        // 2. upload what the budget allows
        int budget = mScheduler.budget();
        for (int i = 0; i < budget; i++) {
            MeshQueue.Entry e = mQueue.poll();
            if (e == null) break;
            mRenderer.upload(e.sectionX, e.sectionY, e.sectionZ, e.mesh);
            mUploadedThisFrame++;
        }

        // 3. draw what survives the frustum
        mCuller.setFromMatrix(viewProj);
        for (int cx = (int) Math.floor((camX - 128) / 16); cx <= (int) Math.floor((camX + 128) / 16); cx++) {
            for (int cz = (int) Math.floor((camZ - 128) / 16); cz <= (int) Math.floor((camZ + 128) / 16); cz++) {
                for (int cy = -4; cy <= 20; cy++) {
                    if (mStore.get(cx, cy, cz) == null) continue;
                    if (!mCuller.isSectionVisible(cx, cy, cz)) continue;
                    mRenderer.draw(cx, cy, cz);
                }
            }
        }
    }

    public int uploadedThisFrame() { return mUploadedThisFrame; }
    public int meshedThisFrame() { return mMeshedThisFrame; }
    public int queued() { return mQueue.size(); }
    public int stored() { return mStore.size(); }
    public int dropped() { return mQueue.dropped(); }
    public int budget() { return mScheduler.budget(); }
    public RemeshPlanner planner() { return mPlanner; }

    public void close() {
        mRenderer.close();
        mStore.clear();
        mQueue.clear();
        mPlanner.clear();
    }
}
