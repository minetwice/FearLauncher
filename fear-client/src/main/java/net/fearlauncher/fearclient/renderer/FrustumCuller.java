package net.fearlauncher.fearclient.renderer;

/**
 * Frustum culling for chunk sections, with no Minecraft types in it.
 *
 * <p>The camera frustum is six planes. A section is a 16-block box. Testing a box against six
 * planes is a handful of multiplies per section, and it throws away everything behind the player
 * and everything outside the field of view - which is most of a loaded world. This is the
 * cheapest large win in a chunk renderer, and it is also the piece that can be tested without a
 * game running, which is why it is written first.
 *
 * <p>Planes are stored as (a, b, c, d) in the usual Ax + By + Cz + D >= 0 inside form.
 */
public final class FrustumCuller {

    /** Six planes, each four floats: a, b, c, d. */
    private final float[] mPlanes = new float[24];

    /**
     * Build the six planes from a view-projection matrix, column-major, as OpenGL and JOML both
     * hand it over.
     *
     * <p>The extraction is Gribb-Hartmann: each plane is a sum or difference of two matrix rows,
     * normalised so the distance test is in world units.
     */
    public void setFromMatrix(float[] m) {
        // left, right, bottom, top, near, far
        setPlane(0, m[3] + m[0], m[7] + m[4], m[11] + m[8], m[15] + m[12]);
        setPlane(1, m[3] - m[0], m[7] - m[4], m[11] - m[8], m[15] - m[12]);
        setPlane(2, m[3] + m[1], m[7] + m[5], m[11] + m[9], m[15] + m[13]);
        setPlane(3, m[3] - m[1], m[7] - m[5], m[11] - m[9], m[15] - m[13]);
        setPlane(4, m[3] + m[2], m[7] + m[6], m[11] + m[10], m[15] + m[14]);
        setPlane(5, m[3] - m[2], m[7] - m[6], m[11] - m[10], m[15] - m[14]);
    }

    private void setPlane(int i, float a, float b, float c, float d) {
        float len = (float) Math.sqrt(a * a + b * b + c * c);
        if (len < 1e-6f) len = 1f;
        int o = i * 4;
        mPlanes[o] = a / len;
        mPlanes[o + 1] = b / len;
        mPlanes[o + 2] = c / len;
        mPlanes[o + 3] = d / len;
    }

    /**
     * Whether a box is worth drawing.
     *
     * <p>Conservative on purpose: a box that straddles a plane counts as visible. Missing a
     * visible section leaves a hole in the world, and that is a far worse failure than drawing a
     * section that turns out to be off-screen.
     */
    public boolean isVisible(float minX, float minY, float minZ,
                             float maxX, float maxY, float maxZ) {
        for (int i = 0; i < 6; i++) {
            int o = i * 4;
            float a = mPlanes[o], b = mPlanes[o + 1], c = mPlanes[o + 2], d = mPlanes[o + 3];

            // the corner furthest along the plane normal
            float x = (a >= 0) ? maxX : minX;
            float y = (b >= 0) ? maxY : minY;
            float z = (c >= 0) ? maxZ : minZ;

            if (a * x + b * y + c * z + d < 0) return false;
        }
        return true;
    }

    /** Convenience for a section at the given chunk coordinates. */
    public boolean isSectionVisible(int sectionX, int sectionY, int sectionZ) {
        float x = sectionX << 4, y = sectionY << 4, z = sectionZ << 4;
        return isVisible(x, y, z, x + 16, y + 16, z + 16);
    }
}
