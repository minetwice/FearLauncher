package net.fearlauncher.fearclient.renderer;

/**
 * Turns a sprite's position in the texture atlas into the four numbers a quad needs.
 *
 * <p>The atlas is one big image; every block texture is a rectangle inside it. A quad needs the
 * corners of that rectangle in 0..1 space, and the mapping is not simply "the sprite's u0..u1" -
 * two things have to be got right or the result is bleeding edges and off-by-half-texel seams:
 *
 * <ul>
 *   <li>Half a texel is inset on every side. Without it, a bilinear fetch at the edge of a sprite
 *       reaches into its neighbour in the atlas and a stone block shows a line of grass along one
 *       edge.</li>
 *   <li>V is flipped. The atlas is stored top-down, the mesh's v runs bottom-up.</li>
 * </ul>
 *
 * <p>Pure arithmetic on floats, so it is checked like everything else here.
 */
public final class AtlasUv {

    private AtlasUv() {}

    /**
     * Write the four corner coordinates for a sprite.
     *
     * @param u0      sprite left, in 0..1 atlas space
     * @param v0      sprite top, in 0..1 atlas space
     * @param u1      sprite right
     * @param v1      sprite bottom
     * @param atlasW  atlas width in texels
     * @param atlasH  atlas height in texels
     * @param out     receives u0, v0, u1, v1 ready for SectionMesh.addQuad
     */
    public static void corners(float u0, float v0, float u1, float v1,
                               int atlasW, int atlasH, float[] out) {
        float halfU = 0.5f / Math.max(1, atlasW);
        float halfV = 0.5f / Math.max(1, atlasH);

        out[0] = u0 + halfU;
        out[1] = v1 - halfV;   // flipped: bottom of the sprite becomes v0
        out[2] = u1 - halfU;
        out[3] = v0 + halfV;
    }

    /**
     * Write the same four corners for a sprite that is drawn rotated a quarter turn.
     *
     * <p>Some blocks - logs, for one - draw their side texture turned on the ends. Getting this
     * wrong is not a crash, it is a plank that runs the wrong way, which is the kind of thing
     * that only shows up on a screenshot.
     */
    public static void cornersRotated(float u0, float v0, float u1, float v1,
                                      int atlasW, int atlasH, float[] out) {
        float halfU = 0.5f / Math.max(1, atlasW);
        float halfV = 0.5f / Math.max(1, atlasH);

        out[0] = u0 + halfU;
        out[1] = v0 + halfV;
        out[2] = u1 - halfU;
        out[3] = v1 - halfV;
    }
}
