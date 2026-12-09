package net.fearlauncher.fearclient.renderer;

/**
 * What the mesher needs to know about the world, and nothing else.
 *
 * <p>Deliberately not a Minecraft type. The mesher is the part that decides what geometry a
 * section produces, and keeping it behind this interface means it can be run against a hand-built
 * world in a test - solid stone, a single layer, a hollow box - and its output counted, without a
 * client, a renderer or a GPU.
 */
public interface BlockView {

    /** Whether this position hides the face of a neighbour. Air does not. */
    boolean isOpaque(int x, int y, int z);

    /** Atlas coordinates for the face of this block pointing in the given direction. */
    void faceUv(int x, int y, int z, int face, float[] outUv);

    /** Packed light for this position: block light high nibble, sky light low. */
    byte lightAt(int x, int y, int z);

    /** Face index constants. */
    int FACE_DOWN = 0;
    int FACE_UP = 1;
    int FACE_NORTH = 2;
    int FACE_SOUTH = 3;
    int FACE_WEST = 4;
    int FACE_EAST = 5;
}
