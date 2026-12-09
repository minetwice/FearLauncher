package net.fearlauncher.fearclient.renderer;

/**
 * Decides how many meshes may be uploaded in one frame.
 *
 * <p>Uploading is not free - it is a buffer write plus, on most drivers, a synchronisation. Doing
 * fifty in a frame turns a smooth frame into a spike, and a spike is exactly what a player
 * notices. Doing one per frame never catches up after a teleport.
 *
 * <p>So the budget adapts. It starts small, grows while frames are cheap, and backs off the
 * moment a frame runs long. The ceiling is low enough that a single upload cannot dominate a
 * frame, and the floor keeps progress happening when the frame time is already tight.
 *
 * <p>Pure arithmetic, no graphics types, so it can be reasoned about and tested on its own.
 */
public final class UploadScheduler {

    /** Never do more than this in a frame, however cheap frames are. */
    public static final int MAX_PER_FRAME = 12;
    /** Always try at least this many, or a heavy scene would never finish loading in. */
    public static final int MIN_PER_FRAME = 1;

    /** Frame time, in nanoseconds, above which the budget is cut. */
    private static final long SLOW_FRAME_NS = 20_000_000L;   // 20 ms ~ 50 fps
    /** Frame time below which the budget may grow. */
    private static final long FAST_FRAME_NS = 12_000_000L;   // 12 ms ~ 83 fps

    private int mBudget = 4;

    /** The number of meshes to upload this frame. */
    public int budget() {
        return mBudget;
    }

    /**
     * Feed back the frame time just measured.
     *
     * @param frameNanos how long the last frame took
     */
    public void observeFrame(long frameNanos) {
        if (frameNanos > SLOW_FRAME_NS) {
            // halve, but never below the floor
            mBudget = Math.max(MIN_PER_FRAME, mBudget / 2);
        } else if (frameNanos < FAST_FRAME_NS) {
            mBudget = Math.min(MAX_PER_FRAME, mBudget + 1);
        }
    }

    public void reset() {
        mBudget = 4;
    }
}
