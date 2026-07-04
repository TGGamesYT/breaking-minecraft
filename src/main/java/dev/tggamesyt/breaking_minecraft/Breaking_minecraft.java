package dev.tggamesyt.breaking_minecraft;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Common entry point. The whole mod is effectively client-side now: the glass
 * effect and both halves of the gameplay (breaking blocks worsens the glass,
 * placing blocks repairs it) run on the client and need no server cooperation.
 * This shared class only carries the mod id / logger used by the client code.
 */
public class Breaking_minecraft implements ModInitializer {
	public static final String MOD_ID = "breaking_minecraft";

	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		LOGGER.info("Breaking Minecraft loaded - mind the glass.");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
