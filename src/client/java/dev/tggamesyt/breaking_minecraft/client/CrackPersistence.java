package dev.tggamesyt.breaking_minecraft.client;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Properties;

import dev.tggamesyt.breaking_minecraft.Breaking_minecraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

/**
 * Saves the crack level per world (and per server), so a world you left badly
 * cracked comes back badly cracked. Stored as a small properties file under the
 * game's config directory.
 */
public final class CrackPersistence {

    private CrackPersistence() {
    }

    private static File file() {
        File dir = new File(Minecraft.getInstance().gameDirectory, "config/breaking_minecraft");
        dir.mkdirs();
        return new File(dir, "world_cracks.properties");
    }

    /** A stable key for the current world / server, or null if it can't be determined. */
    public static String worldKey() {
        Minecraft mc = Minecraft.getInstance();
        String raw;
        if (mc.getSingleplayerServer() != null) {
            raw = "sp/" + mc.getSingleplayerServer().getWorldData().getLevelName();
        } else {
            ServerData server = mc.getCurrentServer();
            if (server == null) {
                return null;
            }
            raw = "mp/" + server.ip;
        }
        return raw.replaceAll("[^a-zA-Z0-9._/-]", "_");
    }

    public static float load(String key) {
        if (key == null) {
            return 0f;
        }
        File f = file();
        if (!f.exists()) {
            return 0f;
        }
        Properties props = new Properties();
        try (FileInputStream in = new FileInputStream(f)) {
            props.load(in);
            return Float.parseFloat(props.getProperty(key, "0"));
        } catch (Exception e) {
            Breaking_minecraft.LOGGER.warn("[breaking_minecraft] could not load saved cracks", e);
            return 0f;
        }
    }

    public static void save(String key, float intensity) {
        if (key == null) {
            return;
        }
        File f = file();
        Properties props = new Properties();
        if (f.exists()) {
            try (FileInputStream in = new FileInputStream(f)) {
                props.load(in);
            } catch (Exception ignored) {
                // start fresh if it's unreadable
            }
        }
        if (intensity <= 0f) {
            props.remove(key);
        } else {
            props.setProperty(key, Float.toString(intensity));
        }
        try (FileOutputStream out = new FileOutputStream(f)) {
            props.store(out, "breaking_minecraft per-world crack levels");
        } catch (Exception e) {
            Breaking_minecraft.LOGGER.warn("[breaking_minecraft] could not save cracks", e);
        }
    }
}
