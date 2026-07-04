package dev.tggamesyt.breaking_minecraft.client;

import java.util.function.Supplier;

import com.mojang.blaze3d.platform.NativeImage;

import dev.tggamesyt.breaking_minecraft.Breaking_minecraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * Control map for the shattered-mirror post-effect, derived from the organic
 * crack raster ({@link ShatterOverlayTexture}).
 *
 * <p>The screen is split into <b>shards</b> by flood-filling the gaps between
 * the cracks, and every pixel (the crack lines too) is then assigned to the
 * shard it belongs to. A shard <b>falls out</b> once the damage passes its
 * threshold: its whole footprint - interior <i>and</i> its crack outline -
 * physically <b>slides down</b> the screen and off the bottom together, leaving
 * a see-through hole. Glass attached to the screen frame is glued (much harder
 * to drop). A latched per-shard timer keeps the fall steady and reversible, and
 * the timers ride across crack changes by shard centroid.</p>
 *
 * <p>When the pane gives out, {@link #beginCollapse()} forces every last shard
 * to drop so the whole window goes fully see-through before the game ends.</p>
 */
public final class ShatterControlTexture {

    public static final Identifier ID =
            Breaking_minecraft.id("textures/effect/shatter_control.png");

    private static final int W = ShatterOverlayTexture.W;
    private static final int H = ShatterOverlayTexture.H;

    private static final float CRACK_T = 0.15f;
    private static final float FALL_THRESHOLD_BASE = 0.18f;
    /** Dominant term: a shard's threshold grows with its distance from the
     *  <b>nearest crack-impact centre</b>, so each impact's hole spreads outward
     *  from where the glass was struck (continuous spread -> no dead presses). */
    private static final float RADIAL_WEIGHT = 1.5f;
    /** Distance (fraction of screen height) used to normalise the radial term. */
    private static final float IMP_NORM = 0.16f;
    /** How much a shard is judged by its <b>farthest</b> point vs its centre. A
     *  big region only drops once it's fully engulfed, so it can't fall as one
     *  piece and then half of it pop back when a crack splits it. */
    private static final float EXTENT_K = 0.6f;
    /** Small secondary terms (smaller shards / a touch of randomness) so it's not
     *  perfect circles, kept well below the radial term to preserve the order. */
    private static final float FALL_AREA_WEIGHT = 0.15f;
    private static final float FALL_JITTER = 0.06f;
    /** Frame-attached shards are glued: a little extra, spread per shard. */
    private static final float EDGE_PIN_MIN = 0.10f;
    private static final float EDGE_PIN_RANGE = 0.30f;
    /** Max passes dilating shard ownership out across the crack lines. */
    private static final int OWNER_DILATE = 8;

    private static final float FALL_RATE = 0.06f;
    private static final float FALL_RANGE = 1.3f;
    private static final int FALL_MAX_PX = (int) (FALL_RANGE * H);
    private static final int FALLING_ALPHA = 240;

    private static DynamicTexture texture;
    private static int[] region;       // shard id per pixel; -1 on a crack
    private static int[] owner;        // shard id per pixel, cracks filled in
    private static int[] oldOwner;     // previous owner map, for carrying timers
    private static float[] oldTimer;   // previous per-shard fall timers
    private static byte[] crackLevel;  // 0, or 85/170/255 on a crack pixel
    private static int[] crackIdx;     // scratch list of crack pixel indices
    private static int[] shardArea;
    private static int[] shardKey;
    private static float[] shardThreshold;
    private static float[] shardOffX;
    private static float[] shardOffY;
    private static float[] shardAtten; // per-shard edge/centre hold (constant within a shard)
    private static float[] shardCx;
    private static float[] shardCy;
    private static float[] shardFallTimer;
    private static int[] shardMinX;
    private static int[] shardMinY;
    private static int[] shardMaxX;
    private static int[] shardMaxY;
    private static float[] shardMaxDist; // farthest distance-to-nearest-impact in the shard
    private static float[] distField;    // per-pixel distance to the nearest impact centre
    private static boolean[] shardBorder;
    private static float[] crackRef;
    private static int shardCount;
    private static boolean registered;
    private static boolean forceCollapse;

    private static float target = 0f;
    private static float offsetScale = 0f; // min(1.4, target); scales the mirror tear
    private static float goneFraction = 0f;
    private static int startedFallingThisTick = 0;

    private ShatterControlTexture() {
    }

    public static float goneFraction() {
        return goneFraction;
    }

    /** Force every remaining shard to drop, for the final crash collapse. */
    public static void beginCollapse() {
        forceCollapse = true;
    }

    public static void ensureRegistered() {
        if (registered) {
            return;
        }
        NativeImage image = new NativeImage(W, H, false);
        fillNeutral(image);
        texture = new DynamicTexture(label(), image);
        Minecraft.getInstance().getTextureManager().register(ID, texture);
        int n = W * H;
        region = new int[n];
        owner = new int[n];
        oldOwner = new int[n];
        oldTimer = new float[n];
        crackLevel = new byte[n];
        crackIdx = new int[n];
        shardArea = new int[n];
        shardKey = new int[n];
        shardThreshold = new float[n];
        shardOffX = new float[n];
        shardOffY = new float[n];
        shardAtten = new float[n];
        shardCx = new float[n];
        shardCy = new float[n];
        shardFallTimer = new float[n];
        shardMinX = new int[n];
        shardMinY = new int[n];
        shardMaxX = new int[n];
        shardMaxY = new int[n];
        shardMaxDist = new float[n];
        shardBorder = new boolean[n];
        registered = true;
    }

    public static void clear() {
        goneFraction = 0f;
        target = 0f;
        shardCount = 0;
        crackRef = null;
        forceCollapse = false;
        if (!registered) {
            return;
        }
        NativeImage image = texture.getPixels();
        if (image != null) {
            fillNeutral(image);
            texture.upload();
        }
    }

    private static void fillNeutral(NativeImage image) {
        int neutral = neutralPixel();
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                image.setPixelABGR(x, y, neutral);
            }
        }
    }

    /**
     * Update for the given damage. The shard layout is only rebuilt when the
     * crack raster actually changed ({@code rasterChanged}); otherwise the
     * existing shards and their fall timers are kept untouched (so a falling
     * shard keeps falling and nothing teleports) and we just re-bake.
     */
    public static void setTarget(float intensity, boolean rasterChanged) {
        ensureRegistered();
        crackRef = ShatterOverlayTexture.crackAlpha();
        if (crackRef == null || texture.getPixels() == null) {
            return;
        }
        target = intensity;
        offsetScale = Math.min(1.4f, target);
        if (rasterChanged || shardCount == 0) {
            rebuild();
        }
        bake();
    }

    /** Re-flood-fill and re-derive the shards (only when the cracks changed). */
    private static void rebuild() {
        // snapshot the old per-pixel owner + its timers, so we can carry fall
        // progress over precisely: any sub-shard of a region keeps that region's
        // state (a fallen hole stays fallen, nothing un-falls or teleports).
        ensureDistField();
        System.arraycopy(owner, 0, oldOwner, 0, W * H);
        System.arraycopy(shardFallTimer, 0, oldTimer, 0, shardCount);
        int oldCount = shardCount;

        shardCount = floodFill(crackRef);
        buildOwners();

        float[][] impacts = ShatterOverlayTexture.impactPoints();
        long seed = ShatterOverlayTexture.sessionSeed();
        float total = W * H;
        float impNorm = IMP_NORM * H;
        for (int s = 0; s < shardCount; s++) {
            long h = hash(seed, shardKey[s]);
            float ang = (h & 0xFFFF) / 65535f * (float) (Math.PI * 2.0);
            float magBase = 0.4f + ((h >>> 16) & 0xFFFF) / 65535f * 0.6f;
            shardOffX[s] = (float) Math.cos(ang) * magBase; // base; bake scales it
            shardOffY[s] = (float) Math.sin(ang) * magBase;
            // Per-shard hold: zero the tear at the very edges and at the centre
            // (computed from the shard's centroid, so it's CONSTANT within the
            // shard - the displacement is uniform per shard, not a smooth global
            // gradient).
            float ex = shardCx[s] / W;
            float ey = shardCy[s] / H;
            float edge = Math.min(Math.min(ex, 1f - ex), Math.min(ey, 1f - ey));
            float cdist = (float) Math.sqrt((ex - 0.5f) * (ex - 0.5f) + (ey - 0.5f) * (ey - 0.5f));
            shardAtten[s] = smoothstep(0f, 0.16f, edge) * smoothstep(0f, 0.18f, cdist);
            float normArea = shardArea[s] / total;
            float jitter = ((h >>> 32) & 0xFFFF) / 65535f * FALL_JITTER;
            // distance of this shard's CENTRE to the nearest impact, blended with
            // how far the shard REACHES (shardMaxDist) so a big region only drops
            // once it's fully engulfed - the hole spreads out from each impact.
            float centDist = Float.MAX_VALUE;
            for (float[] im : impacts) {
                float dx = shardCx[s] - im[0];
                float dy = shardCy[s] - im[1];
                centDist = Math.min(centDist, dx * dx + dy * dy);
            }
            centDist = (float) Math.sqrt(centDist);
            float eff = centDist + EXTENT_K * (shardMaxDist[s] - centDist);
            float radial = eff / impNorm;
            float edgePin = shardBorder[s]
                    ? EDGE_PIN_MIN + ((h >>> 48) & 0xFFFF) / 65535f * EDGE_PIN_RANGE : 0f;
            shardThreshold[s] = FALL_THRESHOLD_BASE + RADIAL_WEIGHT * radial
                    + FALL_AREA_WEIGHT * (float) Math.sqrt(normArea) + jitter + edgePin;

            // Carry the fall progress from whatever was at this shard's centre
            // before. A not-released shard is intact (no teleport); a released
            // one inherits the old state there (so it keeps falling / stays gone).
            if (target <= shardThreshold[s]) {
                shardFallTimer[s] = 0f;
            } else {
                int cx = clampI(Math.round(shardCx[s]), 0, W - 1);
                int cy = clampI(Math.round(shardCy[s]), 0, H - 1);
                int oldId = oldOwner[cy * W + cx];
                shardFallTimer[s] = (oldId >= 0 && oldId < oldCount)
                        ? oldTimer[oldId]
                        : (target > shardThreshold[s] + 0.06f ? 1f : 0f);
            }
        }
    }

    /** Snap straight to the settled state for the target (loading a saved world). */
    public static void snapToTarget() {
        for (int s = 0; s < shardCount; s++) {
            shardFallTimer[s] = (forceCollapse || target > shardThreshold[s]) ? 1f : 0f;
        }
        bake();
    }

    /**
     * Advance the fall animation one tick: released shards drop (timer -> 1),
     * repaired shards rise back (timer -> 0). Returns true while still moving.
     */
    public static boolean tickAnim() {
        if (!registered || crackRef == null) {
            return false;
        }
        boolean active = false;
        startedFallingThisTick = 0;
        for (int s = 0; s < shardCount; s++) {
            float rel = (forceCollapse || target > shardThreshold[s]) ? 1f : 0f;
            float cur = shardFallTimer[s];
            if (cur < rel) {
                if (cur <= 0f) {
                    startedFallingThisTick++; // this shard just broke loose
                }
                // a released shard starts dropping at once - the order is the
                // (radial) threshold order, so no inner shard is left floating
                // while an outer one has already gone.
                cur = Math.min(1f, cur + FALL_RATE);
                active = true;
            } else if (cur > rel) {
                cur = Math.max(0f, cur - FALL_RATE);
                active = true;
            }
            shardFallTimer[s] = cur;
        }
        if (active) {
            bake();
        }
        return active;
    }

    /** How many shards newly began falling on the last {@link #tickAnim} (for the sound). */
    public static int startedFalling() {
        return startedFallingThisTick;
    }

    private static void bake() {
        NativeImage image = texture.getPixels();
        if (image == null || crackRef == null) {
            return;
        }
        try {
            long goneArea = 0;
            // static layer: intact glass + cracks, holes, and vacated footprints
            for (int y = 0; y < H; y++) {
                for (int x = 0; x < W; x++) {
                    int idx = y * W + x;
                    int s = owner[idx];
                    int r = 128;
                    int g = 128;
                    int a = 255;
                    int b = 0;
                    int lvl = crackLevel[idx] & 0xFF;

                    float fp = s >= 0 ? shardFallTimer[s] : 0f;
                    if (s >= 0 && fp >= 0.999f) {
                        a = 0; // fully fallen: hole
                        goneArea++;
                    } else if (s >= 0 && fp > 0f) {
                        a = 0; // vacated; moving copy drawn below
                    } else if (lvl > 0) {
                        b = lvl; // crack on intact glass
                    } else if (s >= 0) {
                        float sc = offsetScale * shardAtten[s];
                        r = encode(shardOffX[s] * sc);
                        g = encode(shardOffY[s] * sc);
                    }
                    image.setPixelABGR(x, y, (a << 24) | (b << 16) | (g << 8) | r);
                }
            }
            // moving layer: scatter each falling shard (interior + its cracks) down
            for (int s = 0; s < shardCount; s++) {
                float fp = shardFallTimer[s];
                if (fp <= 0f || fp >= 0.999f) {
                    continue;
                }
                float dyf = fp * fp * FALL_MAX_PX;
                int gByte = clampByte(Math.round(dyf / (FALL_RANGE * H) * 255f));
                int dy = Math.round(gByte / 255f * FALL_RANGE * H);
                int interior = (FALLING_ALPHA << 24) | (gByte << 8) | 128;
                int minx = shardMinX[s];
                int maxx = shardMaxX[s];
                int miny = shardMinY[s];
                int maxy = shardMaxY[s];
                for (int y = miny; y <= maxy; y++) {
                    int yd = y - dy; // footprint slides down the screen, off the bottom
                    if (yd < 0 || yd >= H) {
                        continue;
                    }
                    int srcRow = y * W;
                    int dstRow = yd * W;
                    for (int x = minx; x <= maxx; x++) {
                        if (owner[srcRow + x] != s) {
                            continue;
                        }
                        int lvl = crackLevel[srcRow + x] & 0xFF;
                        if (lvl > 0) {
                            image.setPixelABGR(x, yd, (255 << 24) | (lvl << 16) | (128 << 8) | 128);
                        } else {
                            image.setPixelABGR(x, yd, interior);
                        }
                    }
                }
            }
            goneFraction = (float) (goneArea / (double) (W * H));
            texture.upload();
        } catch (Throwable t) {
            Breaking_minecraft.LOGGER.error("[breaking_minecraft] crack bake failed", t);
        }
    }

    // ------------------------------------------------------------------

    /** Assign every pixel (crack lines included) to the shard it belongs to. */
    private static void buildOwners() {
        int n = W * H;
        int cn = 0;
        for (int i = 0; i < n; i++) {
            owner[i] = region[i];
            int lv = region[i] < 0 ? level(crackRef[i]) : 0;
            crackLevel[i] = (byte) lv;
            if (region[i] < 0) {
                crackIdx[cn++] = i;
            }
        }
        for (int pass = 0; pass < OWNER_DILATE; pass++) {
            boolean changed = false;
            for (int k = 0; k < cn; k++) {
                int i = crackIdx[k];
                if (owner[i] >= 0) {
                    continue;
                }
                int x = i % W;
                int y = i / W;
                int o = -1;
                if (x > 0 && owner[i - 1] >= 0) {
                    o = owner[i - 1];
                } else if (x < W - 1 && owner[i + 1] >= 0) {
                    o = owner[i + 1];
                } else if (y > 0 && owner[i - W] >= 0) {
                    o = owner[i - W];
                } else if (y < H - 1 && owner[i + W] >= 0) {
                    o = owner[i + W];
                }
                if (o >= 0) {
                    owner[i] = o;
                    changed = true;
                }
            }
            if (!changed) {
                break;
            }
        }
    }

    private static int level(float alpha) {
        if (alpha > 0.7f) {
            return 255;
        }
        if (alpha > 0.4f) {
            return 170;
        }
        return 85;
    }

    private static int encode(float v) {
        int e = Math.round(128f + v * 127f);
        return e < 0 ? 0 : Math.min(255, e);
    }

    private static int clampByte(int v) {
        return v < 0 ? 0 : Math.min(255, v);
    }

    private static int clampI(int v, int lo, int hi) {
        return v < lo ? lo : Math.min(hi, v);
    }

    private static float smoothstep(float a, float b, float x) {
        float t = (x - a) / (b - a);
        t = t < 0f ? 0f : Math.min(1f, t);
        return t * t * (3f - 2f * t);
    }

    private static int neutralPixel() {
        return (255 << 24) | (0 << 16) | (128 << 8) | 128;
    }

    private static long hash(long seed, int key) {
        long h = seed ^ (key * 0x9E3779B97F4A7C15L);
        h ^= (h >>> 30);
        h *= 0xBF58476D1CE4E5B9L;
        h ^= (h >>> 27);
        h *= 0x94D049BB133111EBL;
        h ^= (h >>> 31);
        return h;
    }

    private static Supplier<String> label() {
        return () -> "breaking_minecraft/shatter_control";
    }

    private static int floodFill(float[] crack) {
        java.util.Arrays.fill(region, -1);
        int[] stack = new int[W * H];
        int count = 0;
        for (int start = 0; start < W * H; start++) {
            if (region[start] != -1 || crack[start] > CRACK_T) {
                continue;
            }
            int id = count++;
            shardKey[id] = start;
            int area = 0;
            long sumX = 0;
            long sumY = 0;
            int minx = W;
            int miny = H;
            int maxx = 0;
            int maxy = 0;
            float maxDist = 0f;
            boolean border = false;
            int sp = 0;
            stack[sp++] = start;
            region[start] = id;
            while (sp > 0) {
                int p = stack[--sp];
                int px = p % W;
                int py = p / W;
                area++;
                sumX += px;
                sumY += py;
                if (distField[p] > maxDist) {
                    maxDist = distField[p];
                }
                if (px == 0 || py == 0 || px == W - 1 || py == H - 1) {
                    border = true;
                }
                if (px < minx) {
                    minx = px;
                }
                if (px > maxx) {
                    maxx = px;
                }
                if (py < miny) {
                    miny = py;
                }
                if (py > maxy) {
                    maxy = py;
                }
                if (px > 0) {
                    sp = visit(crack, stack, sp, p - 1, id);
                }
                if (px < W - 1) {
                    sp = visit(crack, stack, sp, p + 1, id);
                }
                if (py > 0) {
                    sp = visit(crack, stack, sp, p - W, id);
                }
                if (py < H - 1) {
                    sp = visit(crack, stack, sp, p + W, id);
                }
            }
            shardArea[id] = area;
            shardCx[id] = sumX / (float) area;
            shardCy[id] = sumY / (float) area;
            shardMinX[id] = minx;
            shardMinY[id] = miny;
            shardMaxX[id] = maxx;
            shardMaxY[id] = maxy;
            shardMaxDist[id] = maxDist;
            shardBorder[id] = border;
        }
        return count;
    }

    /** Precompute, once, each pixel's distance to the nearest crack-impact centre. */
    private static void ensureDistField() {
        if (distField != null) {
            return;
        }
        float[][] pts = ShatterOverlayTexture.impactPoints();
        distField = new float[W * H];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                float best = Float.MAX_VALUE;
                for (float[] p : pts) {
                    float dx = x - p[0];
                    float dy = y - p[1];
                    float d = dx * dx + dy * dy;
                    if (d < best) {
                        best = d;
                    }
                }
                distField[y * W + x] = (float) Math.sqrt(best);
            }
        }
    }

    private static int visit(float[] crack, int[] stack, int sp, int n, int id) {
        if (region[n] == -1 && crack[n] <= CRACK_T) {
            region[n] = id;
            stack[sp++] = n;
        }
        return sp;
    }
}
