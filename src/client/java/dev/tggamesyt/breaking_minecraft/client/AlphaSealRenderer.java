package dev.tggamesyt.breaking_minecraft.client;

import java.util.Optional;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;

import dev.tggamesyt.breaking_minecraft.Breaking_minecraft;
import net.minecraft.resources.Identifier;

/**
 * Forces the whole frame opaque while the pane is still clear.
 *
 * <p>The window uses a transparent framebuffer so the fallen-out shards can show
 * the desktop through. The side effect is that, with no cracks at all, anything
 * the game leaves at alpha &lt; 1 (translucent HUD/GUI bits, the sky, translucent
 * blocks) also lets the desktop leak through. We can't seal that with a post
 * chain - running <i>any</i> post chain on the undamaged frame blacks the window
 * out - so instead we do a single, direct, in-place draw whose pipeline writes
 * <b>only the alpha channel</b> ({@link ColorTargetState#WRITE_ALPHA}) and hard-
 * sets alpha to 1. RGB is mask-disabled and never touched, and the shader can
 * only output alpha 1, so this can raise the window to opaque but can never black
 * it out (the worst a failure can do is silently no-op, leaving the leak).</p>
 *
 * <p>It reuses vanilla's {@code core/screenquad} vertex shader, which builds a
 * full-screen triangle from {@code gl_VertexID} - so no vertex buffer, samplers
 * or uniforms are needed. Vulkan-safe: everything goes through blaze3d, no raw
 * GL.</p>
 */
public final class AlphaSealRenderer {

    private static RenderPipeline pipeline;
    /** Set on any failure so we stop trying (the undamaged leak then just remains). */
    private static boolean failed = false;

    private AlphaSealRenderer() {
    }

    /** Force every pixel of {@code target}'s alpha to 1, leaving RGB untouched. */
    public static void seal(RenderTarget target) {
        if (failed || target == null) {
            return;
        }
        try {
            if (pipeline == null) {
                pipeline = RenderPipeline.builder()
                        .withLocation(Breaking_minecraft.id("pipeline/alpha_seal"))
                        .withVertexShader(Identifier.fromNamespaceAndPath("minecraft", "core/screenquad"))
                        .withFragmentShader(Breaking_minecraft.id("core/alpha_seal"))
                        .withColorTargetState(new ColorTargetState(
                                Optional.empty(), GpuFormat.RGBA8_UNORM, ColorTargetState.WRITE_ALPHA))
                        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                        .withCull(false)
                        .build();
            }
            GpuTextureView view = target.getColorTextureView();
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            // No clear (Optional.empty): load the existing frame and only overwrite alpha.
            try (RenderPass pass = encoder.createRenderPass(
                    () -> "breaking_minecraft alpha seal", view, Optional.empty())) {
                pass.setPipeline(pipeline);
                pass.draw(3, 1, 0, 0); // one full-screen triangle, one instance
            }
        } catch (Throwable t) {
            failed = true;
            Breaking_minecraft.LOGGER.error("[breaking_minecraft] alpha seal failed; disabling it"
                    + " (the clear-window transparency leak will remain, but nothing is broken)", t);
        }
    }
}
