package dev.tggamesyt.breaking_minecraft.client;

import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/**
 * Tracks the glass damage and turns it into the crack/shard control map.
 *
 * <ul>
 *   <li>Every <b>2-4 blocks broken</b> (random) worsens the glass a step further
 *       (with a glass-break sound), the same effect as the F8 debug key. The
 *       damage has <b>no upper limit</b> - cracks keep filling in and ever-bigger
 *       shards keep dropping out.</li>
 *   <li>A fresh break leaves the cracks <i>unstable</i>: over the next moments
 *       they creep a little further on their own until they settle.</li>
 *   <li>The whole effect is a pure function of the damage, so <b>repairing</b>
 *       (lowering it) genuinely closes holes and removes cracks again - every
 *       2-4 blocks placed mends one line of crack (the F9 effect).</li>
 *   <li>The game crashes once at least <b>90%</b> of the screen has fallen out
 *       and is window-transparent (see-through to the desktop).</li>
 * </ul>
 *
 * <p>All mutation happens on the client thread (block-break callback / client
 * tick), so no synchronisation is needed.</p>
 */
public final class GlassShatterState {

    /** Trigger a worsen/repair every 2-4 blocks (random within this range). */
    private static final int INTERVAL_MIN = 2;
    private static final int INTERVAL_MAX = 4;

    private static final float WORSEN_STEP = 0.05f;
    private static final float PROPAGATE_STEP = 0.010f;
    /** Fallen-out fraction at which there is too little left and the game crashes. */
    private static final float CRASH_GONE_FRACTION = 0.90f;

    private static final Random RANDOM = new Random();

    private static int blocksBroken = 0;
    /** Blocks left to break before the next worsen / to place before the next repair. */
    private static int blocksUntilWorsen = nextInterval();
    private static int blocksUntilRepair = nextInterval();
    /** Current damage, {@code >= 0} and unbounded. */
    private static float intensity = 0f;
    /** Pending self-propagation steps while the cracks are still unstable. */
    private static int instability = 0;
    /** Set once the pane has shattered the world for good (so it saves clean). */
    private static boolean crashed = false;
    /** While true, the whole pane is dropping out for the final crash collapse. */
    private static boolean collapsing = false;
    /** Ticks the fully-see-through frame is held before the game crashes. */
    private static int collapseHold = 0;
    /** Throttle so the ice-shatter sound doesn't fire every single tick. */
    private static int iceCooldown = 0;

    /** Hold the empty, see-through window this long before crashing for real. */
    private static final int COLLAPSE_HOLD_TICKS = 12;
    /** Fallen fraction counted as "the whole window is see-through". */
    private static final float FULLY_GONE = 0.995f;

    private GlassShatterState() {
    }

    /** True once this world has been shattered beyond repair (don't re-save its cracks). */
    public static boolean hasCrashed() {
        return crashed;
    }

    /**
     * Repair the glass by one line of crack (the F9 debug key, or every 2-4
     * placed blocks). Because the whole map is recomputed from the damage,
     * lowering it brings cracks and fallen shards genuinely back.
     */
    public static void repairOneLevel() {
        if (intensity <= 0f) {
            return;
        }
        intensity = Math.max(0f, intensity - WORSEN_STEP);
        instability = 0;
        if (intensity <= 0f) {
            ShatterOverlayTexture.clear();
            ShatterControlTexture.clear();
        } else {
            refresh();
        }
        playGlass(0.4f, 1.5f); // a lighter, higher "mending" tick
    }

    /** Restore a saved damage level (per-world persistence). */
    public static void loadFrom(float saved) {
        intensity = Math.max(0f, saved);
        instability = 0;
        crashed = false;
        collapsing = false;
        collapseHold = 0;
        if (intensity > 0f) {
            refresh();
            ShatterControlTexture.snapToTarget(); // show the saved damage at once, no fade-in
        } else {
            ShatterOverlayTexture.clear();
            ShatterControlTexture.clear();
        }
    }

    /**
     * Called whenever the local player successfully breaks a block. Every 2-4
     * blocks (random) the glass worsens one step - exactly the F8 effect.
     */
    public static void onBlockBroken() {
        blocksBroken++;
        if (--blocksUntilWorsen <= 0) {
            blocksUntilWorsen = nextInterval();
            worsenOnce();
        }
    }

    /**
     * Called whenever the local player places a block. Every 2-4 blocks (random)
     * the glass repairs one line of crack - exactly the F9 effect.
     */
    public static void onBlockPlaced() {
        if (--blocksUntilRepair <= 0) {
            blocksUntilRepair = nextInterval();
            repairOneLevel();
        }
    }

    /** A fresh random gap (2-4) before the next break-worsen / place-repair. */
    private static int nextInterval() {
        return INTERVAL_MIN + RANDOM.nextInt(INTERVAL_MAX - INTERVAL_MIN + 1);
    }

    /**
     * Debug: worsen the glass one step right now, exactly as if a block-break
     * threshold had hit. Used by the operator-only debug keybind.
     */
    public static void forceWorsen() {
        worsenOnce();
    }

    private static void worsenOnce() {
        intensity += WORSEN_STEP;
        instability += 2 + RANDOM.nextInt(4);
        // a glass-break sound only when a new crack line actually forms; deeper
        // cracks (higher damage) are louder and lower-pitched, so a worse crack
        // is clearly more noticeable.
        if (refresh()) {
            float loud = Math.min(1f, intensity);
            playGlass(0.45f + loud * 0.35f, 1.25f - loud * 0.5f);
        }
    }

    /**
     * Called every client tick: lets unstable cracks keep creeping until they
     * settle, advances the shard fall-out animation, and once the pane gives out
     * drives the final collapse (the whole window drops out and goes fully
     * see-through) before the game actually crashes.
     */
    public static void clientTick() {
        if (collapsing) {
            // Keep the see-through rendering live; once the whole window is empty
            // and held a moment, crash for real. The crash's own save flow shows
            // the "Saving world" screen, and because reset() is suppressed while
            // collapsing (see reset()), the post-effect keeps painting the
            // see-through over that screen until the window exits.
            ShatterControlTexture.tickAnim();
            if (ShatterControlTexture.startedFalling() > 0 && iceCooldown <= 0) {
                playDeepCrack(0.85f, 0.42f + RANDOM.nextFloat() * 0.2f); // the pane giving way
                iceCooldown = 3;
            }
            if (iceCooldown > 0) {
                iceCooldown--;
            }
            if (ShatterControlTexture.goneFraction() >= FULLY_GONE
                    && ++collapseHold >= COLLAPSE_HOLD_TICKS) {
                throw new RuntimeException("The window shattered beyond repair "
                        + "- too little glass left to hold together.");
            }
            return;
        }
        if (intensity <= 0f) {
            return;
        }
        if (instability > 0 && RANDOM.nextInt(8) == 0) {
            instability--;
            intensity += PROPAGATE_STEP;
            // faint glass tick only when the creep actually adds a crack line
            if (refresh()) {
                playGlass(0.25f, 1.2f + RANDOM.nextFloat() * 0.4f);
            }
        }
        ShatterControlTexture.tickAnim();
        // a heavier, lower glass crack when shards break loose and start dropping
        if (ShatterControlTexture.startedFalling() > 0) {
            if (iceCooldown <= 0) {
                playDeepCrack(0.75f, 0.5f + RANDOM.nextFloat() * 0.22f);
                iceCooldown = 3;
            }
        }
        if (iceCooldown > 0) {
            iceCooldown--;
        }
        checkCrash();
    }

    /** Returns true when new crack lines actually appeared (for the break sound). */
    private static boolean refresh() {
        boolean rasterChanged = ShatterOverlayTexture.regenerate(intensity);
        ShatterControlTexture.setTarget(intensity, rasterChanged);
        return rasterChanged;
    }

    private static void checkCrash() {
        // No ceiling on the cracking itself - the game only gives out once most
        // of the screen has fallen through to the desktop. Then, rather than
        // crashing on the spot, drop the rest of the glass too so the whole
        // window goes see-through before the game ends.
        if (!collapsing && ShatterControlTexture.goneFraction() >= CRASH_GONE_FRACTION) {
            collapsing = true;
            collapseHold = 0;
            crashed = true;
            ShatterControlTexture.beginCollapse();
            // this world is destroyed: wipe its saved crack level so it comes
            // back clean next time it's loaded.
            try {
                CrackPersistence.save(CrackPersistence.worldKey(), 0f);
            } catch (Throwable ignored) {
                // never let the cleanup get in the way of the crash
            }
        }
    }

    /** Glass-break: a new crack line forming. */
    private static void playGlass(float volume, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        mc.getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.GLASS_BREAK, pitch, volume));
    }

    /** A heavier, lower-pitched glass crack: a deeper crack level / a shard dropping. */
    private static void playDeepCrack(float volume, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        mc.getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.GLASS_BREAK, pitch, volume));
    }

    /** Clears all damage, e.g. when leaving a world. */
    public static void reset() {
        // During the final crash the client disconnects from the integrated
        // server, which fires this - but we must NOT wipe the effect, or the
        // "Saving world" screen would render opaque. Keep the see-through alive;
        // the process is exiting anyway.
        if (collapsing) {
            return;
        }
        blocksBroken = 0;
        intensity = 0f;
        instability = 0;
        crashed = false;
        collapseHold = 0;
        ShatterOverlayTexture.clear();
        ShatterControlTexture.clear();
    }

    /** Current damage; {@code 0} means the pane is still clear, otherwise unbounded. */
    public static float getIntensity() {
        return intensity;
    }

    public static int getBlocksBroken() {
        return blocksBroken;
    }
}
