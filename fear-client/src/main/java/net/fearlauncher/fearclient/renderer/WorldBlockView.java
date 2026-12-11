package net.fearlauncher.fearclient.renderer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The bridge between a section being meshed and the game's world.
 *
 * <p>This is the only class in the renderer that knows Minecraft exists. Everything below it -
 * mesher, culler, lighting, store - works on plain values, which is what lets them be checked
 * without a client running.
 *
 * <p>Coordinates handed in are section-local, so this adds the section origin once and works in
 * world space from there. Every lookup goes through the level's own block state cache rather than
 * a copy, so a block that changes mid-mesh is seen as it is at that moment - stale by a frame at
 * most, which the remesh covers.
 *
 * <p>Not yet verified against a running client. The calls are the ones the game itself uses for
 * the same questions, but a wrong method name is a compile error and a wrong assumption about
 * light is not, so the first launch is where this gets proven.
 */
public final class WorldBlockView implements BlockView {

    private int mOriginX, mOriginY, mOriginZ;
    private ClientLevel mLevel;

    @Override
    public void setSection(int x, int y, int z) {
        mOriginX = x << 4;
        mOriginY = y << 4;
        mOriginZ = z << 4;
        mLevel = Minecraft.getInstance().level;
    }

    private BlockState stateAt(int x, int y, int z) {
        if (mLevel == null) return null;
        return mLevel.getBlockState(new BlockPos(mOriginX + x, mOriginY + y, mOriginZ + z));
    }

    /**
     * A block hides its neighbour's face if it is solid and not see-through.
     *
     * <p>canOcclude is the game's own answer to "is this a full cube", and it already excludes
     * glass, leaves and the rest. Using it rather than a list of block types is what keeps this
     * correct for modded blocks too.
     */
    @Override
    public boolean isOpaque(int x, int y, int z) {
        BlockState s = stateAt(x, y, z);
        if (s == null) return false;
        return s.canOcclude();
    }

    /**
     * Atlas coordinates for one face.
     *
     * <p>Left at the full texture for now: the sprite lookup and the atlas stitch are the next
     * piece, and a mesh with the right geometry and a placeholder texture is still a mesh that
     * can be counted and drawn.
     */
    @Override
    public void faceUv(int x, int y, int z, int face, float[] outUv) {
        outUv[0] = 0f;
        outUv[1] = 0f;
        outUv[2] = 1f;
        outUv[3] = 1f;
    }

    /**
     * Packed light at a position: block light in the high nibble, sky light in the low.
     *
     * <p>getMaxLocalRawBrightness is the value the game uses for the same purpose; it already
     * accounts for sky darkening and for the level's ambient light.
     */
    @Override
    public byte lightAt(int x, int y, int z) {
        if (mLevel == null) return (byte) 0xFF;
        BlockPos p = new BlockPos(mOriginX + x, mOriginY + y, mOriginZ + z);
        int block = mLevel.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, p);
        int sky = mLevel.getBrightness(net.minecraft.world.level.LightLayer.SKY, p);
        return (byte) (((block & 0xF) << 4) | (sky & 0xF));
    }
}
