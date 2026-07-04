package dev.tggamesyt.breaking_minecraft.client.mixin;

import dev.tggamesyt.breaking_minecraft.client.GlassShatterRenderer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Paints the cracked-glass overlay on top of the in-game HUD.
 */
@Mixin(Hud.class)
public class GlassOverlayMixin {

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void breaking_minecraft$renderGlass(GuiGraphicsExtractor graphics, DeltaTracker delta,
                                                CallbackInfo ci) {
        GlassShatterRenderer.render(graphics);
    }
}
