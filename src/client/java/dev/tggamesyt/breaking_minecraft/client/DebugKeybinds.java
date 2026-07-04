package dev.tggamesyt.breaking_minecraft.client;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import org.lwjgl.glfw.GLFW;

/**
 * Operator-only debug keys:
 *
 * <ul>
 *   <li><b>F8</b> - worsen the glass one crack level, as if enough blocks had
 *       been broken.</li>
 *   <li><b>F9</b> - repair one line of crack.</li>
 * </ul>
 *
 * <p>Both only do anything when the local player has operator permissions
 * (command level {@code GAMEMASTERS} / op level 2, i.e. cheats): on a server a
 * non-op pressing them is ignored, and in singleplayer they need cheats on.
 * The keys are still consumed either way so presses don't queue up.</p>
 */
public final class DebugKeybinds {

    /** Operator = command level 2 (the usual "cheats" threshold). */
    private static final Permission OP_PERMISSION =
            new Permission.HasCommandLevel(PermissionLevel.GAMEMASTERS);

    private static KeyMapping worsenKey;
    private static KeyMapping repairKey;

    private DebugKeybinds() {
    }

    public static void register() {
        worsenKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.breaking_minecraft.worsen", InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_F8, KeyMapping.Category.DEBUG));
        repairKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.breaking_minecraft.repair", InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_F9, KeyMapping.Category.DEBUG));
    }

    /** Polled each client tick; applies the debug action for operators only. */
    public static void handleInput() {
        if (worsenKey == null || repairKey == null) {
            return;
        }
        // Drain the click queues regardless, so presses can't pile up.
        boolean worsen = false;
        boolean repair = false;
        while (worsenKey.consumeClick()) {
            worsen = true;
        }
        while (repairKey.consumeClick()) {
            repair = true;
        }
        if (!worsen && !repair) {
            return;
        }

        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !player.permissions().hasPermission(OP_PERMISSION)) {
            return; // not an operator -> debug keys do nothing
        }
        if (worsen) {
            GlassShatterState.forceWorsen();
        }
        if (repair) {
            GlassShatterState.repairOneLevel();
        }
    }
}
