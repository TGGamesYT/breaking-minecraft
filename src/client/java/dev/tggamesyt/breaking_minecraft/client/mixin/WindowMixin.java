package dev.tggamesyt.breaking_minecraft.client.mixin;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.GpuBackend;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Asks GLFW for a window with a transparent framebuffer, so that when the glass
 * is blown out the knocked-out shards become genuinely see-through to the
 * desktop behind the game window. The alpha that drives this is written by the
 * shatter post-effect: alpha 1 everywhere the pane is intact, alpha 0 through
 * the fallen-out shards and the displacement gaps.
 *
 * <p>The hint is set immediately before {@code glfwCreateWindow} so nothing can
 * reset it first. With nothing broken the post-effect doesn't run and the whole
 * frame stays opaque, so the window looks completely normal. (Best on
 * compositors that honour per-pixel alpha, e.g. Windows/DWM.)</p>
 */
@Mixin(Window.class)
public class WindowMixin {

    @Inject(method = "createGlfwWindow", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/glfw/GLFW;glfwCreateWindow(IILjava/lang/CharSequence;JJ)J"))
    private static void breaking_minecraft$transparentFramebuffer(
            int width, int height, String title, long monitor, GpuBackend backend,
            CallbackInfoReturnable<Long> cir) {
        GLFW.glfwWindowHint(GLFW.GLFW_TRANSPARENT_FRAMEBUFFER, GLFW.GLFW_TRUE);
    }
}
