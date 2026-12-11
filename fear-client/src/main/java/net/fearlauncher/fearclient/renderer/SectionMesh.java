package net.fearlauncher.fearclient.renderer;

/**
 * The vertex data for one 16x16x16 chunk section.
 *
 * <p>Built off the render thread and handed over as plain arrays, so nothing here touches
 * Minecraft classes and the mesher can be tested on its own. The renderer uploads it; this only
 * decides what the triangles are.
 *
 * <p>Two things make this worth doing over vanilla's per-face quads:
 *
 * <ul>
 *   <li>Faces between two opaque blocks are dropped entirely. In a solid world that is most of
 *       them.</li>
 *   <li>Runs of identical faces along an axis are merged into one quad - greedy meshing. A flat
 *       stone floor of 256 blocks becomes a single quad instead of 256.</li>
 * </ul>
 *
 * <p>Growth is amortised: the arrays start small and double, because a section that is mostly
 * air should not pay for a section that is solid.
 */
public final class SectionMesh {

    /** x, y, z per vertex. */
    private float[] mPositions = new float[3 * 4 * 64];
    /** u, v per vertex. */
    private float[] mUvs = new float[2 * 4 * 64];
    /** packed light: block light in the high nibble, sky light in the low one. */
    private byte[] mLight = new byte[4 * 64];
    /** indices into the vertex arrays. */
    private int[] mIndices = new int[6 * 64];

    private int mVertexCount;
    private int mIndexCount;

    /** Whether anything was emitted at all. */
    public boolean isEmpty() {
        return mIndexCount == 0;
    }

    public float[] positions() { return mPositions; }
    public float[] uvs() { return mUvs; }
    public byte[] light() { return mLight; }
    public int[] indices() { return mIndices; }
    public int vertexCount() { return mVertexCount; }
    public int indexCount() { return mIndexCount; }

    public void reset() {
        mVertexCount = 0;
        mIndexCount = 0;
    }

    /**
     * Add one quad, corners in the order a triangle strip would take them.
     *
     * @param x0..z3 four corners in local section space, 0..16
     * @param u0..v1 texture coordinates, already in atlas space
     * @param light packed light value for the whole quad
     */
    public void addQuad(float x0, float y0, float z0,
                        float x1, float y1, float z1,
                        float x2, float y2, float z2,
                        float x3, float y3, float z3,
                        float u0, float v0, float u1, float v1,
                        byte light) {
        ensureVertices(4);
        ensureIndices(6);

        int v = mVertexCount;
        int p = v * 3, t = v * 2;
        mPositions[p] = x0;     mPositions[p + 1] = y0;  mPositions[p + 2] = z0;
        mPositions[p + 3] = x1; mPositions[p + 4] = y1;  mPositions[p + 5] = z1;
        mPositions[p + 6] = x2; mPositions[p + 7] = y2;  mPositions[p + 8] = z2;
        mPositions[p + 9] = x3; mPositions[p + 10] = y3; mPositions[p + 11] = z3;

        mUvs[t] = u0;     mUvs[t + 1] = v1;
        mUvs[t + 2] = u1; mUvs[t + 3] = v1;
        mUvs[t + 4] = u1; mUvs[t + 5] = v0;
        mUvs[t + 6] = u0; mUvs[t + 7] = v0;

        mLight[v] = light;
        mLight[v + 1] = light;
        mLight[v + 2] = light;
        mLight[v + 3] = light;

        int i = mIndexCount;
        mIndices[i] = v;
        mIndices[i + 1] = v + 1;
        mIndices[i + 2] = v + 2;
        mIndices[i + 3] = v;
        mIndices[i + 4] = v + 2;
        mIndices[i + 5] = v + 3;

        mVertexCount += 4;
        mIndexCount += 6;
    }

    /** Copy another mesh's contents, replacing this one's. */
    public void addFrom(SectionMesh other) {
        reset();
        ensureVertices(other.mVertexCount);
        ensureIndices(other.mIndexCount);
        System.arraycopy(other.mPositions, 0, mPositions, 0, other.mVertexCount * 3);
        System.arraycopy(other.mUvs, 0, mUvs, 0, other.mVertexCount * 2);
        System.arraycopy(other.mLight, 0, mLight, 0, other.mVertexCount);
        System.arraycopy(other.mIndices, 0, mIndices, 0, other.mIndexCount);
        mVertexCount = other.mVertexCount;
        mIndexCount = other.mIndexCount;
    }

    private void ensureVertices(int add) {
        int need = (mVertexCount + add) * 3;
        if (need <= mPositions.length) return;
        int cap = Math.max(need, mPositions.length * 2);
        float[] np = new float[cap];
        System.arraycopy(mPositions, 0, np, 0, mPositions.length);
        mPositions = np;

        float[] nu = new float[(mVertexCount + add) * 2 > mUvs.length
                ? Math.max((mVertexCount + add) * 2, mUvs.length * 2) : mUvs.length];
        System.arraycopy(mUvs, 0, nu, 0, mUvs.length);
        mUvs = nu;

        byte[] nl = new byte[mVertexCount + add > mLight.length
                ? Math.max(mVertexCount + add, mLight.length * 2) : mLight.length];
        System.arraycopy(mLight, 0, nl, 0, mLight.length);
        mLight = nl;
    }

    private void ensureIndices(int add) {
        int need = mIndexCount + add;
        if (need <= mIndices.length) return;
        int[] ni = new int[Math.max(need, mIndices.length * 2)];
        System.arraycopy(mIndices, 0, ni, 0, mIndices.length);
        mIndices = ni;
    }
}
