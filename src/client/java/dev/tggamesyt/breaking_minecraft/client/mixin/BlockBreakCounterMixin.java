package dev.tggamesyt.breaking_minecraft.client.mixin;

import dev.tggamesyt.breaking_minecraft.client.GlassShatterState;
import net.minecraft.core.BlockPos;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Counts every block the local player destroys, to worsen the glass (each break
 * has a 1-in-20 chance to crack it further). Repairing is handled separately and
 * entirely client-side by placing blocks (see {@code BlockPlaceMixin}).
 */
@Mixin(MultiPlayerGameMode.class)
public class BlockBreakCounterMixin {

    @Inject(method = "destroyBlock", at = @At("RETURN"))
    private void breaking_minecraft$onDestroyBlock(BlockPos pos,
                                                   CallbackInfoReturnable<Boolean> cir) {
        if (Boolean.TRUE.equals(cir.getReturnValue())) {
            GlassShatterState.onBlockBroken();
        }
    }
}
