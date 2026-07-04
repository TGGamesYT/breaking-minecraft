package dev.tggamesyt.breaking_minecraft.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

public class Breaking_minecraftClient implements ClientModInitializer {

	/** The current world's save key, captured on join (it may be gone by disconnect). */
	private static String worldKey = null;

	@Override
	public void onInitializeClient() {
		// Operator-only debug keys: F8 worsens a crack level, F9 repairs one.
		// DebugKeybinds.register();

		// Let unstable cracks keep creeping a little each tick until they settle,
		// and poll the debug keys.
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			GlassShatterState.clientTick();
			DebugKeybinds.handleInput();
		});

		// Per-world persistence: restore on join, save on leave. The key is
		// captured on join because the world/server may be gone by disconnect.
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
				client.execute(() -> {
					worldKey = CrackPersistence.worldKey();
					GlassShatterState.loadFrom(CrackPersistence.load(worldKey));
				}));

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			// If the pane shattered the world for good, save it clean (0) so it
			// comes back uncracked; otherwise persist the current crack level.
			float toSave = GlassShatterState.hasCrashed() ? 0f : GlassShatterState.getIntensity();
			CrackPersistence.save(worldKey, toSave);
			worldKey = null;
			GlassShatterState.reset();
		});
	}
}
