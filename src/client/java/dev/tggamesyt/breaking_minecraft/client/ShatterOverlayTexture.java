package dev.tggamesyt.breaking_minecraft.client;

import java.util.Random;
import java.util.function.Supplier;

import com.mojang.blaze3d.platform.NativeImage;

import dev.tggamesyt.breaking_minecraft.Breaking_minecraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * Rasterises the crack pattern procedurally at runtime. It keeps the soft alpha
 * buffer (consumed by {@link ShatterControlTexture} to build the mirror shards)
 * <i>and</i> bakes that buffer into a {@link DynamicTexture} that is blitted
 * over the HUD - the reliable crack visual, drawn whether or not the
 * shattered-mirror post-effect is available.
 *
 * <p>A fresh, cumulative crack layout is rolled per game session.</p>
 */
public final class ShatterOverlayTexture {

    /** Texture id blitted by {@link GlassShatterRenderer}. */
    public static final Identifier ID = Breaking_minecraft.id("shatter_overlay");

    public static final int W = 1024;
    public static final int H = 576;

    private static final float CX = W * 0.5f;
    private static final float CY = H * 0.46f;
    private static final float TAU = (float) (Math.PI * 2.0);

    /** Centres of the big impact webs. */
    private static final float[][] IMPACTS = {
            {CX, CY},
            {W * 0.30f, H * 0.62f}, {W * 0.72f, H * 0.34f}, {W * 0.20f, H * 0.30f},
            {W * 0.80f, H * 0.66f}, {W * 0.50f, H * 0.80f}, {W * 0.45f, H * 0.18f},
            {W * 0.12f, H * 0.15f}, {W * 0.88f, H * 0.20f}, {W * 0.15f, H * 0.85f},
            {W * 0.85f, H * 0.82f},
    };

    /** Every crack centre (the big impacts + the scattered web cracks). */
    private static float[][] fallCenters;

    /** All crack-impact centres, so shards fall out from the nearest one. */
    public static float[][] impactPoints() {
        buildEventsIfNeeded();
        return fallCenters;
    }

    /** A different crack layout every session. */
    private static final long SESSION_SEED = new Random().nextLong();

    private static DynamicTexture texture;
    private static float[] alpha;
    private static Random rng;
    /** Number of crack events active last redraw; -1 forces a redraw. */
    private static int lastActiveCount = -1;

    private record CrackEvent(float threshold, long seed, Runnable draw) {
    }

    private static CrackEvent[] events;

    private ShatterOverlayTexture() {
    }

    /** The soft crack-alpha buffer (W*H) from the last {@link #regenerate}. */
    public static float[] crackAlpha() {
        return alpha;
    }

    /** The per-session seed, so the shard map rolls consistent offsets. */
    public static long sessionSeed() {
        return SESSION_SEED;
    }

    /** Wipe back to clear glass. */
    public static void clear() {
        lastActiveCount = -1;
        if (alpha == null) {
            return;
        }
        java.util.Arrays.fill(alpha, 0f);
        commit();
    }

    /**
     * Redraw the cracks for the given damage intensity. Strictly cumulative: a
     * higher intensity is the same pane broken further. Returns {@code true} only
     * when the active crack set actually changed (so the shard map can skip the
     * expensive rebuild when nothing new cracked).
     */
    public static boolean regenerate(float intensity) {
        ensureCreated();
        buildEventsIfNeeded();
        int active = 0;
        for (CrackEvent e : events) {
            if (intensity + 1e-4f >= e.threshold()) {
                active++;
            }
        }
        if (active == lastActiveCount) {
            return false; // same cracks as last time - nothing to redraw
        }
        lastActiveCount = active;
        java.util.Arrays.fill(alpha, 0f);
        for (CrackEvent e : events) {
            if (intensity + 1e-4f >= e.threshold()) {
                rng = new Random(e.seed());
                e.draw().run();
            }
        }
        commit();
        return true;
    }

    private static void buildEventsIfNeeded() {
        if (events != null) {
            return;
        }
        Random master = new Random(SESSION_SEED);
        java.util.List<CrackEvent> list = new java.util.ArrayList<>();

        float a0 = master.nextFloat() * TAU;
        add(list, master, 0.0f, () -> crack(CX, CY, a0, 240, 2.2f, 0.85f, 1));
        for (int i = 0; i < 6; i++) {
            float ang = master.nextFloat() * TAU;
            float len = 180 + master.nextFloat() * 160;
            add(list, master, 0.05f + i * 0.010f, () -> crack(CX, CY, ang, len, 2.4f, 0.92f, 2));
        }
        add(list, master, 0.14f, () -> impact(CX, CY, 11, 300, 3, 0.92f));

        float[][] impacts = {
                {W * 0.30f, H * 0.62f, 0.26f}, {W * 0.72f, H * 0.34f, 0.40f},
                {W * 0.20f, H * 0.30f, 0.52f}, {W * 0.80f, H * 0.66f, 0.62f},
                {W * 0.50f, H * 0.80f, 0.70f}, {W * 0.45f, H * 0.18f, 0.78f},
        };
        for (float[] im : impacts) {
            float x = im[0];
            float y = im[1];
            add(list, master, im[2], () -> impact(x, y, 9, 270, 2, 0.9f));
        }
        float[][] corners = {
                {W * 0.12f, H * 0.15f, 0.66f}, {W * 0.88f, H * 0.20f, 0.72f},
                {W * 0.15f, H * 0.85f, 0.80f}, {W * 0.85f, H * 0.82f, 0.86f},
        };
        for (float[] c : corners) {
            float x = c[0];
            float y = c[1];
            add(list, master, c[2], () -> impact(x, y, 8, 240, 2, 0.88f));
        }
        java.util.List<float[]> centers = new java.util.ArrayList<>();
        for (float[] im : IMPACTS) {
            centers.add(new float[] {im[0], im[1]});
        }
        for (int i = 0; i < 70; i++) {
            float x = master.nextFloat() * W;
            float y = master.nextFloat() * H;
            centers.add(new float[] {x, y});
            add(list, master, 0.18f + (i / 70f) * 0.80f, () -> web(x, y, 0.72f));
        }
        // Extra cracks hugging the frame, so the big edge/corner shards get
        // broken into smaller pieces instead of dropping out as one slab.
        for (int i = 0; i < 30; i++) {
            float x;
            float y;
            if (master.nextBoolean()) {
                x = master.nextFloat() * W;
                y = (master.nextBoolean() ? master.nextFloat() * 0.22f
                        : 0.78f + master.nextFloat() * 0.22f) * H;
            } else {
                y = master.nextFloat() * H;
                x = (master.nextBoolean() ? master.nextFloat() * 0.22f
                        : 0.78f + master.nextFloat() * 0.22f) * W;
            }
            final float fx = x;
            final float fy = y;
            centers.add(new float[] {fx, fy});
            add(list, master, 0.28f + (i / 30f) * 0.66f, () -> web(fx, fy, 0.7f));
        }
        fallCenters = centers.toArray(new float[0][]);
        events = list.toArray(new CrackEvent[0]);
    }

    private static void add(java.util.List<CrackEvent> list, Random master,
                            float threshold, Runnable draw) {
        list.add(new CrackEvent(threshold, master.nextLong(), draw));
    }

    // ------------------------------------------------------------------
    // Crack primitives
    // ------------------------------------------------------------------

    private static void stamp(float cx, float cy, float radius, float strength) {
        int minX = Math.max(0, (int) (cx - radius));
        int maxX = Math.min(W - 1, (int) (cx + radius));
        int minY = Math.max(0, (int) (cy - radius));
        int maxY = Math.min(H - 1, (int) (cy + radius));
        float inv = 1f / Math.max(0.5f, radius);
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                float dx = x - cx;
                float dy = y - cy;
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                float a = strength * (1f - d * inv);
                if (a <= 0f) {
                    continue;
                }
                int idx = y * W + x;
                if (a > alpha[idx]) {
                    alpha[idx] = a;
                }
            }
        }
    }

    private static void line(float x0, float y0, float x1, float y1,
                             float width, float strength) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        int steps = Math.max(1, (int) (len / Math.max(0.75f, width * 0.5f)));
        for (int i = 0; i <= steps; i++) {
            float t = (float) i / steps;
            float x = x0 + dx * t;
            float y = y0 + dy * t;
            stamp(x, y, width * 1.8f, strength * 0.22f);
            stamp(x, y, width * 0.6f, strength);
        }
    }

    private static void crack(float x, float y, float angle, float length,
                              float width, float strength, int branchDepth) {
        crack(x, y, angle, length, width, strength, branchDepth, 10);
    }

    private static void crack(float x, float y, float angle, float length,
                              float width, float strength, int branchDepth, int segs) {
        float segLen = length / segs;
        float a = angle;
        for (int i = 0; i < segs; i++) {
            a += (rng.nextFloat() - 0.5f) * 0.36f;
            float nx = x + (float) Math.cos(a) * segLen;
            float ny = y + (float) Math.sin(a) * segLen;
            float t = (float) i / segs;
            float w = Math.max(1f, width * (1f - t));
            float s = strength * (1f - 0.55f * t);
            line(x, y, nx, ny, w, s);
            if (branchDepth > 0 && rng.nextFloat() < 0.16f) {
                crack(nx, ny, a + (rng.nextBoolean() ? 1 : -1) * (0.5f + rng.nextFloat() * 0.6f),
                        length * (0.3f + rng.nextFloat() * 0.25f),
                        w * 0.7f, s * 0.8f, branchDepth - 1, Math.max(4, segs - 3));
            }
            x = nx;
            y = ny;
        }
    }

    private static void ring(float cx, float cy, float radius, float strength, float jitter) {
        int points = 16;
        float px = 0;
        float py = 0;
        for (int i = 0; i <= points; i++) {
            float ang = (float) i / points * TAU;
            float r = radius * (1f + (rng.nextFloat() - 0.5f) * 2f * jitter);
            float x = cx + (float) Math.cos(ang) * r;
            float y = cy + (float) Math.sin(ang) * r;
            if (i > 0) {
                // closed ring (no gaps) so it encloses cells with the radials
                line(px, py, x, y, 1.8f, strength);
            }
            px = x;
            py = y;
        }
    }

    private static void impact(float cx, float cy, int radials, float maxLen,
                               int rings, float strength) {
        float base = rng.nextFloat() * TAU;
        for (int i = 0; i < radials; i++) {
            float ang = base + (float) i / radials * TAU + (rng.nextFloat() - 0.5f) * 0.3f;
            crack(cx, cy, ang, maxLen * (0.55f + rng.nextFloat() * 0.45f),
                    2f + rng.nextFloat() * 1.4f, strength, 2);
        }
        for (int r = 0; r < rings; r++) {
            ring(cx, cy, maxLen * (0.12f + 0.16f * r) * (0.85f + rng.nextFloat() * 0.3f),
                    strength * 0.85f, 0.14f);
        }
    }

    private static void web(float nx, float ny, float strength) {
        int spokes = 2 + rng.nextInt(3);
        for (int s = 0; s < spokes; s++) {
            crack(nx, ny, rng.nextFloat() * TAU, 60 + rng.nextFloat() * 160,
                    1f + rng.nextFloat() * 1.2f, strength * (0.5f + rng.nextFloat() * 0.4f), 1, 7);
        }
    }

    // ------------------------------------------------------------------
    // Texture
    // ------------------------------------------------------------------

    private static void ensureCreated() {
        if (texture != null) {
            return;
        }
        alpha = new float[W * H];
        NativeImage image = new NativeImage(W, H, false);
        Supplier<String> label = () -> "breaking_minecraft/shatter_overlay";
        texture = new DynamicTexture(label, image);
        Minecraft.getInstance().getTextureManager().register(ID, texture);
    }

    /** Bake the alpha buffer into the texture: glassy white cores with a dark bevel,
     *  transparent everywhere else. */
    private static void commit() {
        NativeImage image = texture.getPixels();
        if (image == null) {
            return;
        }
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                float a = alpha[y * W + x];
                int al;
                int rgb;
                if (a <= 0.02f) {
                    float up = (x > 0 && y > 0) ? alpha[(y - 1) * W + (x - 1)] : 0f;
                    if (up > 0.25f) {
                        al = 130;
                        rgb = 0x0C0E14; // dark bevel just below a crack
                    } else {
                        al = 0;
                        rgb = 0; // transparent - game shows through
                    }
                } else {
                    if (a > 1f) {
                        a = 1f;
                    }
                    al = (int) (a * 235f);
                    rgb = 0xECF4FF; // glassy white core
                }
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                image.setPixelABGR(x, y, (al << 24) | (b << 16) | (g << 8) | r);
            }
        }
        texture.upload();
    }
}
