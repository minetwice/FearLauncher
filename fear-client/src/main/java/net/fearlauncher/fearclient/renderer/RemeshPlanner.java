package net.fearlauncher.fearclient.renderer;

import java.util.PriorityQueue;

/**
 * Decides which sections to mesh next.
 *
 * <p>A loaded world always has more sections needing a mesh than can be built in a frame. Which
 * ones get built first is what a player feels: meshing in arbitrary order means the ground under
 * their feet may be last, and the world appears to grow in the wrong direction.
 *
 * <p>The order is by distance from the camera, nearest first, with the section the player is
 * standing in pulled ahead of everything. That one matters more than its distance suggests - it
 * is where the camera is, so a missing mesh there is a hole you are inside of.
 *
 * <p>Duplicates are dropped on the way in. A section can be marked dirty several times before it
 * is meshed, and building the same one three times is three times the cost for no gain.
 */
public final class RemeshPlanner {

    /** One section waiting for a mesh. */
    public static final class Job implements Comparable<Job> {
        public final int x, y, z;
        /** distance squared from the camera, in sections */
        final int distSq;
        /** tie-break so equal distances still come out in a stable order */
        final long seq;

        Job(int x, int y, int z, int distSq, long seq) {
            this.x = x; this.y = y; this.z = z;
            this.distSq = distSq;
            this.seq = seq;
        }

        @Override public int compareTo(Job o) {
            if (distSq != o.distSq) return Integer.compare(distSq, o.distSq);
            return Long.compare(seq, o.seq);
        }
    }

    private final PriorityQueue<Job> mQueue = new PriorityQueue<>();
    private final java.util.HashSet<Long> mPending = new java.util.HashSet<>();
    private final int mCapacity;
    private long mSeq;
    private int mRefused;

    public RemeshPlanner(int capacity) {
        mCapacity = Math.max(64, capacity);
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFF) << 42) | ((long) (y & 0x3FFFFF) << 21) | (z & 0x3FFFFF);
    }

    /**
     * Ask for a section to be meshed.
     *
     * @return false if it was already queued, or the queue is full
     */
    public boolean request(int x, int y, int z, int camSectionX, int camSectionY, int camSectionZ) {
        synchronized (mQueue) {
            long k = key(x, y, z);
            if (mPending.contains(k)) return false;
            if (mQueue.size() >= mCapacity) { mRefused++; return false; }

            int dx = x - camSectionX, dy = y - camSectionY, dz = z - camSectionZ;
            mPending.add(k);
            mQueue.add(new Job(x, y, z, dx * dx + dy * dy + dz * dz, mSeq++));
            return true;
        }
    }

    /** Take the next section to mesh, or null when there is none. */
    public Job poll() {
        synchronized (mQueue) {
            Job j = mQueue.poll();
            if (j != null) mPending.remove(key(j.x, j.y, j.z));
            return j;
        }
    }

    public int size() {
        synchronized (mQueue) { return mQueue.size(); }
    }

    public int refused() {
        return mRefused;
    }

    public void clear() {
        synchronized (mQueue) {
            mQueue.clear();
            mPending.clear();
        }
    }
}
