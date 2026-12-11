package net.fearlauncher.fearclient.renderer;

/**
 * Runs the mesher against hand-built worlds and prints what came out.
 *
 * <p>A main method rather than a JUnit test on purpose: this module is built per Minecraft
 * version by CI and has no test harness, but the mesher has no Minecraft types in it either, so
 * it can be compiled and run on its own. If the numbers here are wrong the geometry is wrong,
 * and that is much cheaper to find than a hole in the world.
 */
public final class MesherCheck {
    private MesherCheck() {}

    /** A world that is solid below y and air above. */
    private static final class Flat implements BlockView {
        final int height;
        Flat(int h) { height = h; }
        @Override public void setSection(int sx, int sy, int sz) {}
        @Override public boolean isOpaque(int x, int y, int z) { return y < height; }
        @Override public void faceUv(int x, int y, int z, int f, float[] o) {
            o[0] = 0; o[1] = 0; o[2] = 1; o[3] = 1;
        }
        @Override public byte lightAt(int x, int y, int z) { return (byte) 0xFF; }
    }

    /** A world that is solid everywhere. */
    private static final class Solid implements BlockView {
        @Override public void setSection(int sx, int sy, int sz) {}
        @Override public boolean isOpaque(int x, int y, int z) { return true; }
        @Override public void faceUv(int x, int y, int z, int f, float[] o) {
            o[0] = 0; o[1] = 0; o[2] = 1; o[3] = 1;
        }
        @Override public byte lightAt(int x, int y, int z) { return (byte) 0xFF; }
    }

    /** One block at the origin, nothing else. */
    private static final class Single implements BlockView {
        @Override public void setSection(int sx, int sy, int sz) {}
        @Override public boolean isOpaque(int x, int y, int z) {
            return x == 0 && y == 0 && z == 0;
        }
        @Override public void faceUv(int x, int y, int z, int f, float[] o) {
            o[0] = 0; o[1] = 0; o[2] = 1; o[3] = 1;
        }
        @Override public byte lightAt(int x, int y, int z) { return (byte) 0xFF; }
    }

    public static void main(String[] args) {
        GreedyMesher mesher = new GreedyMesher();
        SectionMesh mesh = new SectionMesh();

        int failures = 0;

        // A full 16-high solid column: only the top face of the column is exposed, so the whole
        // section should collapse to a single quad.
        mesher.mesh(new Flat(16), 0, 0, 0, mesh);
        failures += expect("full solid section -> 1 quad", 4, mesh.vertexCount());

        /* Flat is an infinite world, so the neighbours to the side are solid too and the sides of
           the slab are hidden - only the top is exposed, and it merges to one quad. The earlier
           expectation of five quads was wrong, not the mesher. */
        mesher.mesh(new Flat(1), 0, 0, 0, mesh);
        failures += expect("one-block slab -> 1 quad", 4, mesh.vertexCount());

        // Solid everywhere: nothing is exposed, so nothing should be emitted.
        mesher.mesh(new Solid(), 0, 0, 0, mesh);
        failures += expect("enclosed solid -> nothing", 0, mesh.vertexCount());

        // A single block with air around it: six faces, none mergeable.
        mesher.mesh(new Single(), 0, 0, 0, mesh);
        failures += expect("single block -> 6 quads", 6 * 4, mesh.vertexCount());

        // --- MeshQueue: refuses past its ceiling rather than growing without bound ---
        MeshQueue q = new MeshQueue(16);
        SectionMesh dummy = new SectionMesh();
        int accepted = 0;
        for (int i = 0; i < 40; i++) {
            if (q.offer(new MeshQueue.Entry(0, i, 0, dummy))) accepted++;
        }
        failures += expect("queue accepts up to capacity", 16, accepted);
        failures += expect("queue reports the refusals", 24, q.dropped());

        // --- UploadScheduler: backs off on a slow frame, grows on a fast one ---
        UploadScheduler sched = new UploadScheduler();
        int start = sched.budget();
        sched.observeFrame(30_000_000L);                 // 30 ms, slow
        failures += expect("slow frame halves the budget", Math.max(1, start / 2), sched.budget());
        sched.observeFrame(5_000_000L);                  // 5 ms, fast
        failures += expect("fast frame grows the budget",
                Math.min(UploadScheduler.MAX_PER_FRAME, Math.max(1, start / 2) + 1), sched.budget());
        for (int i = 0; i < 50; i++) sched.observeFrame(1_000_000L);
        failures += expect("budget is capped", UploadScheduler.MAX_PER_FRAME, sched.budget());

        // --- LightingModel ---
        failures += expectFloat("open corner is fully lit", 1.0f,
                LightingModel.ao(false, false, false));
        failures += expectFloat("three sides is darkest", 0.48f,
                LightingModel.ao(true, true, true));
        failures += expectFloat("two sides is darker than one",
                -1f, LightingModel.ao(true, true, false) < LightingModel.ao(true, false, false) ? -1f : 1f);

        // 0x50 = block 5, sky 0 ; 0x30 = block 3, sky 0 -> average 0x40
        failures += expect("light average keeps the nibbles apart", 0x40,
                LightingModel.average((byte) 0x50, (byte) 0x30) & 0xFF);

        // full sky, no block light: shading must not touch the sky nibble
        failures += expect("shading leaves sky alone", 0x0F,
                LightingModel.shade((byte) 0x0F, 0.48f) & 0xFF);

        // --- SectionStore: evicts the least recently used ---
        SectionStore store = new SectionStore(64);
        for (int i = 0; i < 100; i++) store.put(i, 0, 0, new SectionMesh());
        failures += expect("store holds only its capacity", 64, store.size());
        failures += expect("store counted the evictions", 36, store.evictions());

        // touching an old entry keeps it alive
        store.clear();
        SectionStore s2 = new SectionStore(64);
        for (int i = 0; i < 64; i++) s2.put(i, 0, 0, new SectionMesh());
        s2.get(0, 0, 0);                       // 0 becomes most recent
        s2.put(64, 0, 0, new SectionMesh());   // should evict 1, not 0
        failures += expect("touch keeps a section alive", 1,
                s2.get(0, 0, 0) != null ? 1 : 0);

        // radius drop
        /* 20x20 is 400 sections, so the store must hold all of them or eviction confuses the count.
           The radius test is a circle, not a square: dx*dx+dz*dz <= 16 from the corner (0,0) keeps
           17 sections - 5 along each axis, tapering to 1 at the diagonal. 81 would be the square. */
        SectionStore s3 = new SectionStore(512);
        for (int x = 0; x < 20; x++) for (int z = 0; z < 20; z++) s3.put(x, 0, z, new SectionMesh());
        failures += expect("store holds the whole 20x20", 400, s3.size());
        s3.dropBeyond(0, 0, 4);
        failures += expect("radius drop keeps the 17 in the circle", 17, s3.size());

        // --- AtlasUv: half-texel inset, and v flipped ---
        float[] uv = new float[4];
        AtlasUv.corners(0.25f, 0.25f, 0.5f, 0.5f, 1024, 1024, uv);
        failures += expectFloat("uv left is inset by half a texel",
                0.25f + 0.5f / 1024f, uv[0]);
        failures += expectFloat("uv bottom comes from the sprite top",
                0.25f + 0.5f / 1024f, uv[3]);

        AtlasUv.cornersRotated(0.25f, 0.25f, 0.5f, 0.5f, 1024, 1024, uv);
        failures += expectFloat("rotated uv keeps the sprite's own top",
                0.25f + 0.5f / 1024f, uv[1]);

        // --- RemeshPlanner: nearest first, no duplicates ---
        RemeshPlanner plan = new RemeshPlanner(64);
        plan.request(10, 0, 0, 0, 0, 0);     // far
        plan.request(1, 0, 0, 0, 0, 0);      // near
        plan.request(5, 0, 0, 0, 0, 0);      // middle
        RemeshPlanner.Job first = plan.poll();
        failures += expect("nearest section is meshed first", 1, first == null ? -1 : first.x);
        RemeshPlanner.Job second = plan.poll();
        failures += expect("then the middle one", 5, second == null ? -1 : second.x);

        // duplicates are dropped
        RemeshPlanner d = new RemeshPlanner(64);
        boolean a1 = d.request(3, 0, 3, 0, 0, 0);
        boolean a2 = d.request(3, 0, 3, 0, 0, 0);
        failures += expect("first request accepted", 1, a1 ? 1 : 0);
        failures += expect("second request refused", 0, a2 ? 1 : 0);
        failures += expect("only one job queued", 1, d.size());

        // capacity is respected
        RemeshPlanner cap = new RemeshPlanner(64);
        int acc = 0;
        for (int i = 0; i < 200; i++) if (cap.request(i, 0, 0, 0, 0, 0)) acc++;
        failures += expect("planner fills to capacity", 64, acc);

        // --- SectionRenderer.NoOp: the pipeline can run end to end without a GPU ---
        SectionRenderer r = new SectionRenderer.NoOp();
        r.init();
        for (int i = 0; i < 7; i++) r.upload(0, i, 0, new SectionMesh());
        r.release(0, 0, 0);
        r.draw(0, 1, 0);
        r.close();
        failures += expect("no-op renderer counts its uploads", 7,
                ((SectionRenderer.NoOp) r).uploads());

        System.out.println(failures == 0
                ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED");
        if (failures != 0) System.exit(1);
    }

    private static int expectFloat(String what, float want, float got) {
        boolean ok = Math.abs(want - got) < 1e-4f;
        System.out.printf("%-34s want %6.3f got %6.3f %s%n", what, want, got, ok ? "ok" : "FAIL");
        return ok ? 0 : 1;
    }

    private static int expect(String what, int wantVertices, int gotVertices) {
        boolean ok = wantVertices == gotVertices;
        System.out.printf("%-34s want %4d  got %4d  %s%n",
                what, wantVertices, gotVertices, ok ? "ok" : "FAIL");
        return ok ? 0 : 1;
    }
}
