package dev.tggamesyt.breaking_minecraft.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;

/**
 * Blits the cracked-glass overlay full-screen over the HUD. This is the reliable
 * crack visual; the shattered-mirror post-effect (when available) then displaces
 * the whole frame - including these cracks - into shards.
 */
public final class GlassShatterRenderer {

    private GlassShatterRenderer() {
    }

    public static void render(GuiGraphicsExtractor graphics) {
        if (GlassShatterState.getIntensity() <= 0f) {
            return;
        }
        // When the mirror post-effect is running it draws the cracks itself
        // (screen-aligned, so they're not distorted). Only fall back to blitting
        // the overlay if the post-effect has failed.
        if (!ShatterPostProcessor.isFailed()) {
            return;
        }
        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();
        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                ShatterOverlayTexture.ID,
                0, 0,
                0.0f, 0.0f,
                screenW, screenH,
                screenW, screenH,
                0xFFFFFFFF
        );
    }
}
