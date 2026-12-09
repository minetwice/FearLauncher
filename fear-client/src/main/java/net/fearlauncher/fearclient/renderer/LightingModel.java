package net.fearlauncher.fearclient.renderer;

/**
 * Smooth lighting and ambient occlusion, computed while meshing.
 *
 * <p>Both are per-vertex values, which means they belong here rather than in a shader: the work
 * is done once when the section is meshed, not every frame for every pixel. That is the whole
 * reason a meshed renderer is faster than vanilla's per-quad lighting.
 *
 * <p>Smooth lighting averages the four blocks that touch a vertex. Ambient occlusion darkens a
 * vertex that sits in a corner between solid blocks, because less light reaches it - the
 * three-neighbour case is darkest, the one-neighbour case barely at all.
 *
 * <p>The classic AO mistake is doing the four samples per face instead of per vertex, which gives
 * flat faces with visible seams. The samples below are taken at the vertex, in the plane of the
 * face, using the two edge neighbours and the diagonal.
 */
public final class LightingModel {

    /** AO levels, 0 = fully open, 3 = cornered on three sides. */
    private static final float[] AO = { 1.0f, 0.78f, 0.62f, 0.48f };

    private LightingModel() {}

    /**
     * Ambient occlusion for one vertex of a face.
     *
     * @param side1   whether the block along the first edge is solid
     * @param side2   whether the block along the second edge is solid
     * @param corner  whether the block diagonally between them is solid
     * @return 0..1 multiplier, 1 being fully lit
     */
    public static float ao(boolean side1, boolean side2, boolean corner) {
        if (side1 && side2) return AO[3];
        int n = (side1 ? 1 : 0) + (side2 ? 1 : 0) + (corner ? 1 : 0);
        return AO[Math.min(3, n)];
    }

    /**
     * Average two packed light values into one.
     *
     * <p>Packed as block light in the high nibble and sky light in the low one, the same layout
     * the game uses. Averaging the nibbles separately keeps a torch from bleeding into the sky
     * value.
     */
    public static byte average(byte a, byte b) {
        int ab = (a >> 4) & 0xF, as = a & 0xF;
        int bb = (b >> 4) & 0xF, bs = b & 0xF;
        int rb = (ab + bb) / 2;
        int rs = (as + bs) / 2;
        return (byte) ((rb << 4) | rs);
    }

    /** Average four packed light values. */
    public static byte average(byte a, byte b, byte c, byte d) {
        return average(average(a, b), average(c, d));
    }

    /**
     * Combine light and occlusion into the byte the mesh stores.
     *
     * <p>Occlusion is folded into the block-light nibble rather than kept separately: it is a
     * multiplier on the final brightness, and doing it here means the fragment shader stays a
     * single texture fetch plus one multiply.
     */
    public static byte shade(byte light, float ao) {
        int block = (light >> 4) & 0xF;
        int sky = light & 0xF;
        block = Math.round(block * ao);
        return (byte) ((block << 4) | sky);
    }
}
