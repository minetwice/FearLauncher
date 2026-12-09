package net.fearlauncher.fearclient.renderer;

import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Hands finished meshes to the render thread without letting the queue grow without bound.
 *
 * <p>Meshing runs on worker threads; the upload has to happen on the render thread, because that
 * is where the GPU buffers live. Between the two sits this.
 *
 * <p>The bound matters. When the player turns quickly, or teleports, the world asks for far more
 * sections than can be meshed in a frame. Left alone the queue grows until memory runs out, and
 * the game stalls trying to catch up with work that is already out of date. Two rules keep that
 * from happening:
 *
 * <ul>
 *   <li>The queue has a ceiling. Once it is reached, new work is refused rather than queued, and
 *       the section keeps its old mesh - visibly stale, but the game stays playable.</li>
 *   <li>The render thread takes a fixed number per frame. Draining it all in one frame produces
 *       a long frame, which is the stutter this is meant to avoid.</li>
 * </ul>
 */
public final class MeshQueue {

    /** One finished mesh, waiting for an upload. */
    public static final class Entry {
        public final int sectionX, sectionY, sectionZ;
        public final SectionMesh mesh;

        public Entry(int x, int y, int z, SectionMesh mesh) {
            this.sectionX = x;
            this.sectionY = y;
            this.sectionZ = z;
            this.mesh = mesh;
        }
    }

    private final ArrayDeque<Entry> mReady = new ArrayDeque<>();
    private final int mCapacity;
    private final AtomicInteger mDropped = new AtomicInteger();

    public MeshQueue(int capacity) {
        mCapacity = Math.max(16, capacity);
    }

    /** Called from a worker. False means the queue is full and the caller should drop the mesh. */
    public boolean offer(Entry e) {
        synchronized (mReady) {
            if (mReady.size() >= mCapacity) {
                mDropped.incrementAndGet();
                return false;
            }
            mReady.addLast(e);
            return true;
        }
    }

    /** Called from the render thread. Returns null when there is nothing left. */
    public Entry poll() {
        synchronized (mReady) {
            return mReady.pollFirst();
        }
    }

    public int size() {
        synchronized (mReady) {
            return mReady.size();
        }
    }

    /** How many meshes were refused because the queue was full. */
    public int dropped() {
        return mDropped.get();
    }

    public void clear() {
        synchronized (mReady) {
            mReady.clear();
        }
    }
}
