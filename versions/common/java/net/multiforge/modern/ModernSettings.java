package net.multiforge.modern;

import java.io.IOException;
import java.io.InputStream;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.apache.logging.log4j.LogManager;

/**
 * Settings of the 1.18+ builds, kept in {@code config/multiforge.properties}.
 * These builds only parallelize explosions, so they do not share the 1.16.5 TOML file.
 */
public final class ModernSettings {

    public volatile boolean enabled = true;
    public float minExplosionRadius = 2.0f;
    public boolean parallelExposure = true;
    public int minExposureEntities = 16;
    public int computeThreads = 0;
    public long timeoutMs = 5000L;
    /** 1.21.1 only: tick vanilla entities zone by zone. */
    public volatile boolean parallelEntities = true;
    public int zoneChunks = 3;
    public double minParallelMillis = 2.0;
    /** A player's view of entities is redone after moving this far; 0 = every movement packet. */
    public double trackingStepBlocks = 4.0;

    /** Reads the file, creating it with defaults if missing. An existing file is never rewritten. */
    public static ModernSettings load(Path path) {
        ModernSettings settings = new ModernSettings();
        try {
            if (Files.isRegularFile(path)) {
                Properties p = new Properties();
                try (InputStream in = Files.newInputStream(path)) {
                    p.load(in);
                }
                settings.apply(p);
            } else {
                if (path.getParent() != null) {
                    Files.createDirectories(path.getParent());
                }
                try (Writer out = Files.newBufferedWriter(path, StandardCharsets.ISO_8859_1)) {
                    out.write("# MultiForge settings\n"
                        + "enabled=true\n"
                        + "# Smaller explosions stay on the server thread\n"
                        + "minExplosionRadius=2.0\n"
                        + "# Compute how exposed each entity is to the blast on workers\n"
                        + "parallelExposure=true\n"
                        + "minExposureEntities=16\n"
                        + "# 0 = one per processor\n"
                        + "computeThreads=0\n"
                        + "# Give up on workers after this long and let vanilla handle the explosion\n"
                        + "timeoutMs=5000\n"
                        + "# 1.21.1 only: tick vanilla mobs, items and projectiles in parallel zones\n"
                        + "parallelEntities=true\n"
                        + "zoneChunks=3\n"
                        + "minParallelMillis=2.0\n"
                        + "# A player's view of entities is redone after moving this far; 0 = every movement packet\n"
                        + "trackingStepBlocks=4.0\n");
                }
            }
        } catch (IOException e) {
            LogManager.getLogger("MultiForge").warn("Could not access {}: {}", path, e.toString());
        }
        return settings;
    }

    @Override
    public String toString() {
        return "enabled=" + enabled + " minExplosionRadius=" + minExplosionRadius
            + " parallelExposure=" + parallelExposure + " minExposureEntities=" + minExposureEntities
            + " computeThreads=" + computeThreads + " timeoutMs=" + timeoutMs;
    }

    void apply(Properties p) {
        enabled = Boolean.parseBoolean(p.getProperty("enabled", String.valueOf(enabled)).trim());
        parallelEntities = Boolean.parseBoolean(p.getProperty("parallelEntities", String.valueOf(parallelEntities)).trim());
        try {
            zoneChunks = Math.max(2, Math.min(32, Integer.parseInt(p.getProperty("zoneChunks", String.valueOf(zoneChunks)).trim())));
            minParallelMillis = Math.max(0.0, Double.parseDouble(p.getProperty("minParallelMillis", String.valueOf(minParallelMillis)).trim()));
            trackingStepBlocks = Math.max(0.0, Math.min(16.0,
                Double.parseDouble(p.getProperty("trackingStepBlocks", String.valueOf(trackingStepBlocks)).trim())));
            parallelExposure = Boolean.parseBoolean(p.getProperty("parallelExposure", String.valueOf(parallelExposure)).trim());
            minExposureEntities = Math.max(2, Integer.parseInt(p.getProperty("minExposureEntities", String.valueOf(minExposureEntities)).trim()));
            minExplosionRadius = Float.parseFloat(p.getProperty("minExplosionRadius", String.valueOf(minExplosionRadius)).trim());
            computeThreads = Math.max(0, Integer.parseInt(p.getProperty("computeThreads", String.valueOf(computeThreads)).trim()));
            timeoutMs = Math.max(1000L, Long.parseLong(p.getProperty("timeoutMs", String.valueOf(timeoutMs)).trim()));
        } catch (NumberFormatException e) {
            LogManager.getLogger("MultiForge").warn("Invalid number in multiforge.properties: {}", e.getMessage());
        }
    }
}
