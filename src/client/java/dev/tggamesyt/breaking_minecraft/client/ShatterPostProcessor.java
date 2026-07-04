package dev.tggamesyt.breaking_minecraft.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;

import dev.tggamesyt.breaking_minecraft.Breaking_minecraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.Identifier;

/**
 * Runs the shattered-mirror post-effect over the finished frame: it resamples
 * the image per shard (the broken-mirror displacement) and punches see-through
 * holes where a shard has fallen out.
 *
 * <p>The shatter chain only runs once there is actual damage. Running <i>any</i>
 * post chain on the undamaged frame blacks the transparent-framebuffer window
 * out (the chain's output ends up fully transparent before the desktop
 * compositor reads it), so while the pane is clear we do <b>not</b> run a post
 * chain - instead {@link AlphaSealRenderer} does a direct, in-place, alpha-only
 * draw that forces the clear frame opaque (so the transparent window doesn't leak
 * the desktop through the game's own translucent pixels) without the post-chain
 * machinery that causes the black-out. A not-ready lookup at startup just
 * retries; a genuine processing failure disables the shatter chain (the overlay
 * is then the fallback).</p>
 */
public final class ShatterPostProcessor {

    private static final Identifier POST_ID = Breaking_minecraft.id("shatter");

    /** Set only on a real processing failure (not on "not loaded yet"). */
    private static boolean processFailed = false;
    private static boolean loggedNotReady = false;

    private ShatterPostProcessor() {
    }

    /** True once the post-effect has hit a real failure (the overlay is the fallback). */
    public static boolean isFailed() {
        return processFailed;
    }

    @SuppressWarnings("deprecation") // PostChain#process is how the vanilla menu blur runs too
    public static void process(RenderTarget mainTarget, GraphicsResourceAllocator allocator) {
        // No damage: don't run a post chain (it would black the transparent
        // window out). Just force the clear frame opaque in place so the window
        // doesn't leak the desktop through the game's own translucent pixels.
        if (GlassShatterState.getIntensity() <= 0f) {
            AlphaSealRenderer.seal(mainTarget);
            return;
        }
        if (processFailed) {
            return;
        }
        ShatterControlTexture.ensureRegistered();

        PostChain chain;
        try {
            chain = Minecraft.getInstance().getShaderManager()
                    .getPostChain(POST_ID, LevelTargetBundle.MAIN_TARGETS);
        } catch (Throwable notReady) {
            // Shaders not loaded yet - retry next frame, do NOT disable.
            if (!loggedNotReady) {
                loggedNotReady = true;
                Breaking_minecraft.LOGGER.info("[breaking_minecraft] shatter post chain not"
                        + " ready yet; will retry once shaders finish loading");
            }
            return;
        }
        if (chain == null) {
            return;
        }

        try {
            chain.process(mainTarget, allocator);
        } catch (Throwable t) {
            processFailed = true;
            Breaking_minecraft.LOGGER.error("[breaking_minecraft] shatter post-effect failed"
                    + " while processing; disabling it", t);
        }
    }
}
