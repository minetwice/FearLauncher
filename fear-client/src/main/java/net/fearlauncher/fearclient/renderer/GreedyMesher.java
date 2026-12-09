package net.fearlauncher.fearclient.renderer;

/**
 * Turns a 16x16x16 section into quads, merging runs of identical faces.
 *
 * <p>The loop is the usual one: for each of the three axes, walk the sixteen slices along it, and
 * for each slice build a 16x16 mask of which faces are exposed and what they look like. Then
 * greedily expand each mask cell right and down while the neighbour matches, emit one quad, and
 * clear what was covered.
 *
 * <p>Why it is worth the code: a flat stone floor is 256 identical up-faces. Vanilla emits 256
 * quads; this emits one. A wall of the same block is one quad per slice. In a normal world the
 * triangle count falls by roughly half, and on flat or repetitive terrain by far more.
 *
 * <p>Faces are only emitted where the neighbour is not opaque - the same test vanilla does, just
 * done once per slice instead of once per block.
 */
public final class GreedyMesher {

    private static final int SIZE = 16;
    private static final int SLICE = SIZE * SIZE;

    /** per-slice mask of face keys, 0 meaning nothing to draw. */
    private final int[] mMask = new int[SLICE];
    /** which face each mask cell belongs to, for the uv lookup. */
    private final byte[] mMaskFace = new byte[SLICE];

    private final float[] sUv = new float[4];

    /**
     * Mesh one section.
     *
     * @param view     the world, offset so that (0,0,0) is the section's own corner
     * @param originX  section origin in world blocks, for the light and uv lookups
     * @param out      mesh to fill; cleared first
     */
    public void mesh(BlockView view, int originX, int originY, int originZ, SectionMesh out) {
        out.reset();

        for (int axis = 0; axis < 3; axis++) {
            int u = (axis + 1) % 3;
            int v = (axis + 2) % 3;

            int[] pos = new int[3];
            int[] q = new int[3];

            q[axis] = 1;

            for (pos[axis] = 0; pos[axis] < SIZE; pos[axis]++) {
              /* Two passes, one per direction along the axis. A single pass could only record one
                 of the two faces a cell can have, and the else-if made it worse: an isolated block
                 produced three quads instead of six, which the mesher check caught as 12 vertices
                 where 24 were expected. */
              for (int dir = 0; dir < 2; dir++) {
                buildMask(view, originX, originY, originZ, axis, u, v, pos, dir == 0);

                for (int j = 0; j < SIZE; j++) {
                    for (int i = 0; i < SIZE; ) {
                        int k = j * SIZE + i;
                        int key = mMask[k];
                        if (key == 0) { i++; continue; }

                        // widen along u
                        int w = 1;
                        while (i + w < SIZE && mMask[k + w] == key) w++;

                        // widen along v
                        int h = 1;
                        boolean done = false;
                        while (j + h < SIZE && !done) {
                            for (int c = 0; c < w; c++) {
                                if (mMask[k + c + h * SIZE] != key) { done = true; break; }
                            }
                            if (!done) h++;
                        }

                        emitQuad(view, originX, originY, originZ, axis, u, v, pos, i, j, w, h, k, out);

                        for (int yy = 0; yy < h; yy++) {
                            for (int xx = 0; xx < w; xx++) {
                                mMask[k + xx + yy * SIZE] = 0;
                            }
                        }
                        i += w;
                    }
                }
              }
            }
        }
    }

    private void buildMask(BlockView view, int ox, int oy, int oz,
                           int axis, int u, int v, int[] pos, boolean positive) {
        java.util.Arrays.fill(mMask, 0);

        int[] p = new int[3];
        int[] n = new int[3];

        for (int j = 0; j < SIZE; j++) {
            for (int i = 0; i < SIZE; i++) {
                p[axis] = pos[axis]; p[u] = i; p[v] = j;

                boolean self = view.isOpaque(ox + p[0], oy + p[1], oz + p[2]);

                // the two directions along the axis
                n[0] = p[0]; n[1] = p[1]; n[2] = p[2]; n[axis] += 1;
                boolean pos1 = view.isOpaque(ox + n[0], oy + n[1], oz + n[2]);

                n[0] = p[0]; n[1] = p[1]; n[2] = p[2]; n[axis] -= 1;
                boolean neg1 = view.isOpaque(ox + n[0], oy + n[1], oz + n[2]);

                int k = j * SIZE + i;

                if (!self) continue;

                boolean exposed = positive ? !pos1 : !neg1;
                if (exposed) {
                    mMask[k] = positive ? 1 : 2;
                    mMaskFace[k] = (byte) faceFor(axis, positive);
                }
            }
        }
    }

    private static int faceFor(int axis, boolean positive) {
        switch (axis) {
            case 0: return positive ? BlockView.FACE_EAST : BlockView.FACE_WEST;
            case 1: return positive ? BlockView.FACE_UP : BlockView.FACE_DOWN;
            default: return positive ? BlockView.FACE_SOUTH : BlockView.FACE_NORTH;
        }
    }

    private void emitQuad(BlockView view, int ox, int oy, int oz,
                          int axis, int u, int v, int[] pos,
                          int i, int j, int w, int h, int key, SectionMesh out) {
        int face = mMaskFace[(j * SIZE) + i];
        boolean positive = (key == 1);

        int[] p = new int[3];
        p[axis] = pos[axis] + (positive ? 1 : 0);
        p[u] = i;
        p[v] = j;

        int bx = ox + p[0], by = oy + p[1], bz = oz + p[2];
        view.faceUv(bx, by, bz, face, sUv);
        byte light = view.lightAt(bx, by, bz);

        float x0 = p[0], y0 = p[1], z0 = p[2];
        float du = w, dv = h;

        float x1, y1, z1, x2, y2, z2, x3, y3, z3;
        if (axis == 1) {
            x1 = x0;      y1 = y0; z1 = z0 + dv;
            x2 = x0 + du; y2 = y0; z2 = z0 + dv;
            x3 = x0 + du; y3 = y0; z3 = z0;
        } else if (axis == 0) {
            x1 = x0; y1 = y0;      z1 = z0 + dv;
            x2 = x0; y2 = y0 + du; z2 = z0 + dv;
            x3 = x0; y3 = y0 + du; z3 = z0;
        } else {
            x1 = x0;      y1 = y0; z1 = z0;
            x2 = x0;      y2 = y0 + dv; z2 = z0;
            x3 = x0 + du; y3 = y0 + dv; z3 = z0;
        }

        out.addQuad(x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
                sUv[0], sUv[1], sUv[2], sUv[3], light);
    }
}
