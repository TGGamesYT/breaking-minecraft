package dev.tggamesyt.breaking_minecraft.client.mixin;

import dev.tggamesyt.breaking_minecraft.client.GlassShatterState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Client-side repair: placing blocks repairs the glass - every 2-4 placed
 * blocks (random) mends one line of crack, the F9 effect.
 *
 * <p>The whole mechanic lives on the client, so it needs no server cooperation -
 * it works on vanilla servers and in singleplayer alike. We hook
 * {@link BlockItem#place} at RETURN and only act on the local player's
 * client-side placement (in singleplayer this also runs on the integrated server
 * thread, which the {@code isClientSide} guard filters out), counting each block
 * actually placed.</p>
 */
@Mixin(BlockItem.class)
public class BlockPlaceMixin {

    @Inject(method = "place", at = @At("RETURN"))
    private void breaking_minecraft$onPlace(BlockPlaceContext context,
                                            CallbackInfoReturnable<InteractionResult> cir) {
        InteractionResult result = cir.getReturnValue();
        if (result == null || !result.consumesAction()) {
            return; // nothing was actually placed
        }
        Level level = context.getLevel();
        if (level == null || !level.isClientSide()) {
            return; // only the client-side prediction repairs the view
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || context.getPlayer() != mc.player) {
            return; // only the local player's own placements
        }
        GlassShatterState.onBlockPlaced(); // every 2-4 placed blocks repairs one line
    }
}
