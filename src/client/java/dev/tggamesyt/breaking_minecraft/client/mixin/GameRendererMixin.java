package dev.tggamesyt.breaking_minecraft.client.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import dev.tggamesyt.breaking_minecraft.client.ShatterPostProcessor;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Runs the shattered-mirror post-effect over the finished frame, right after the
 * world and HUD have been drawn into the main target (mirroring how vanilla runs
 * its own post chains, e.g. the menu blur).
 */
@Mixin(GameRenderer.class)
public class GameRendererMixin {

    @Shadow
    @Final
    private RenderTarget mainRenderTarget;

    @Shadow
    @Final
    private CrossFrameResourcePool resourcePool;

    @Inject(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At("TAIL"))
    private void breaking_minecraft$shatter(DeltaTracker deltaTracker, boolean renderLevel,
                                            CallbackInfo ci) {
        ShatterPostProcessor.process(mainRenderTarget, resourcePool);
    }
}
