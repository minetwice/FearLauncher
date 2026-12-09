package net.fearlauncher.fearclient.renderer;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Keeps finished meshes, with a ceiling and a least-recently-used eviction.
 *
 * <p>A loaded world has thousands of sections and a phone has a few hundred megabytes. Meshing is
 * expensive enough that throwing a mesh away when the player looks away and rebuilding it when
 * they look back is felt as a stutter, so the store keeps as many as it can afford and evicts the
 * ones that have gone longest without being drawn.
 *
 * <p>Eviction is by count rather than by bytes: a section's mesh size varies with its geometry,
 * and a byte budget that is exact enough to be useful costs more bookkeeping than it saves. The
 * count is set from the device's heap at startup.
 *
 * <p>Access order is maintained by re-inserting on every touch, which is what makes
 * LinkedHashMap in access-order mode behave as an LRU.
 */
public final class SectionStore {

    private static final class Key {
        final int x, y, z;
        Key(int x, int y, int z) { this.x = x; this.y = y; this.z = z; }
        @Override public boolean equals(Object o) {
            if (!(o instanceof Key)) return false;
            Key k = (Key) o;
            return k.x == x && k.y == y && k.z == z;
        }
        @Override public int hashCode() {
            return (x * 31 + y) * 31 + z;
        }
    }

    private final LinkedHashMap<Key, SectionMesh> mMap;
    private final int mCapacity;
    private int mEvictions;

    public SectionStore(int capacity) {
        mCapacity = Math.max(64, capacity);
        mMap = new LinkedHashMap<Key, SectionMesh>(mCapacity, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Key, SectionMesh> eldest) {
                boolean evict = size() > mCapacity;
                if (evict) mEvictions++;
                return evict;
            }
        };
    }

    public void put(int x, int y, int z, SectionMesh mesh) {
        synchronized (mMap) {
            mMap.put(new Key(x, y, z), mesh);
        }
    }

    /** Fetch, marking the section as recently used. */
    public SectionMesh get(int x, int y, int z) {
        synchronized (mMap) {
            return mMap.get(new Key(x, y, z));
        }
    }

    public void remove(int x, int y, int z) {
        synchronized (mMap) {
            mMap.remove(new Key(x, y, z));
        }
    }

    public int size() {
        synchronized (mMap) {
            return mMap.size();
        }
    }

    public int evictions() {
        return mEvictions;
    }

    public int capacity() {
        return mCapacity;
    }

    public void clear() {
        synchronized (mMap) {
            mMap.clear();
        }
    }

    /**
     * Drop everything outside the given radius of the camera, which is what happens when a player
     * walks far enough that whole regions are no longer reachable.
     */
    public void dropBeyond(int cx, int cz, int radiusSections) {
        int r2 = radiusSections * radiusSections;
        synchronized (mMap) {
            Iterator<Map.Entry<Key, SectionMesh>> it = mMap.entrySet().iterator();
            while (it.hasNext()) {
                Key k = it.next().getKey();
                int dx = k.x - cx, dz = k.z - cz;
                if (dx * dx + dz * dz > r2) it.remove();
            }
        }
    }
}
