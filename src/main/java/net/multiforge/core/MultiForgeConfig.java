package net.multiforge.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Production configuration for MultiForge 1.16.5.
 * Loaded from and persisted to {@code config/multiforge.toml} without external TOML runtime dependencies.
 */
public final class MultiForgeConfig {

    public boolean enabled = true;
    public boolean parallelExplosions = true;
    public boolean parallelExplosionExposure = true;
    public boolean regionParallelEntities = true;
    public int entityParallelThreshold = 64;
    public boolean parallelMobTicking = true;
    public boolean parallelBlockEntities = false;
    public int blockEntityParallelThreshold = 64;
    public boolean chunkFastPath = true;
    public boolean unlockBackgroundThreads = true;
    public int backgroundThreads = 0; // 0 = auto: min(cores - 1, 24)

    public int zoneThreads = 0; // 0 = auto: cores - 1
    public int zoneChunks = 3; // side of a zone, in chunks
    public double trackingStepBlocks = 4.0; // 0 = as vanilla
    public double minParallelMillis = 2.0;
    public int computeWorkerThreads = 0; // 0 = auto: cores

    public long regionTimeoutMs = 5000L;

    public boolean nativeBackendEnabled = true;
    public String entityDenylist = "minecraft:player,minecraft:villager,minecraft:wandering_trader,minecraft:bee,"
        + "minecraft:ender_dragon,minecraft:wither,minecraft:ender_pearl,minecraft:fishing_bobber";

    private volatile Set<String> parsedDenylist = parseDenylist(entityDenylist);

    public int effectiveZoneThreads() {
        if (zoneThreads > 0) return zoneThreads;
        return Math.max(2, Runtime.getRuntime().availableProcessors() - 1);
    }

    public int effectiveComputeThreads() {
        if (computeWorkerThreads > 0) return computeWorkerThreads;
        return Math.max(2, Runtime.getRuntime().availableProcessors());
    }

    public int effectiveBackgroundThreads() {
        if (backgroundThreads > 0) return Math.max(1, backgroundThreads);
        int cores = Runtime.getRuntime().availableProcessors();
        return Math.max(1, Math.min(24, cores - 1));
    }

    public boolean isEntityDenylisted(String registryName) {
        if (registryName == null) return true;
        return parsedDenylist.contains(registryName);
    }

    private static Set<String> parseDenylist(String csv) {
        if (csv == null || csv.trim().isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> set = new HashSet<>();
        for (String part : csv.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                set.add(trimmed);
            }
        }
        return Collections.unmodifiableSet(set);
    }

    public static MultiForgeConfig loadOrCreate(Path path) {
        MultiForgeConfig cfg = new MultiForgeConfig();
        if (Files.isRegularFile(path)) {
            // Never rewrite an existing file: that dropped user comments, and replaced the
            // whole config with defaults whenever it could not be read.
            cfg.reloadFrom(path);
            return cfg;
        }
        try {
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            Files.write(path, cfg.toToml().getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
        return cfg;
    }

    public void reloadFrom(Path path) {
        if (!Files.isRegularFile(path)) return;
        try {
            String content = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
            applyToml(content);
        } catch (IOException e) {
            System.err.println("[MultiForge] Could not read " + path + ": " + e);
        }
    }

    public void applyToml(String content) {
        Map<String, String> kv = new HashMap<>();
        String section = "";
        for (String rawLine : content.split("\\r?\\n")) {
            String line = stripComment(rawLine).trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length() - 1).trim();
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq).trim();
            String val = line.substring(eq + 1).trim();
            if (val.length() >= 2 && ((val.startsWith("\"") && val.endsWith("\"")) || (val.startsWith("'") && val.endsWith("'")))) {
                val = val.substring(1, val.length() - 1);
            }
            String fullKey = section.isEmpty() ? key : (section + "." + key);
            kv.put(fullKey, val);
            kv.put(key, val);
        }

        enabled = getBool(kv, "general.enabled", enabled);
        parallelExplosions = getBool(kv, "explosions.parallelExplosions", parallelExplosions);
        parallelExplosionExposure = getBool(kv, "explosions.parallelExplosionExposure", parallelExplosionExposure);
        regionParallelEntities = getBool(kv, "entities.regionParallelEntities", regionParallelEntities);
        entityParallelThreshold = Math.max(8, getInt(kv, "entities.entityParallelThreshold", entityParallelThreshold));
        parallelMobTicking = getBool(kv, "entities.parallelMobTicking", parallelMobTicking);
        parallelBlockEntities = getBool(kv, "blockEntities.parallelBlockEntities", parallelBlockEntities);
        blockEntityParallelThreshold = Math.max(8, getInt(kv, "blockEntities.blockEntityParallelThreshold", blockEntityParallelThreshold));
        chunkFastPath = getBool(kv, "chunks.chunkFastPath", chunkFastPath);
        unlockBackgroundThreads = getBool(kv, "threading.unlockBackgroundThreads", unlockBackgroundThreads);
        backgroundThreads = Math.max(0, getInt(kv, "threading.backgroundThreads", backgroundThreads));
        zoneThreads = Math.max(0, getInt(kv, "zones.zoneThreads", zoneThreads));
        minParallelMillis = Math.max(0.0, getDouble(kv, "zones.minParallelMillis", minParallelMillis));
        zoneChunks = Math.max(2, Math.min(32, getInt(kv, "zones.zoneChunks", zoneChunks)));
        trackingStepBlocks = Math.max(0.0, Math.min(16.0, getDouble(kv, "zones.trackingStepBlocks", trackingStepBlocks)));
        computeWorkerThreads = Math.max(0, getInt(kv, "threading.computeWorkerThreads", computeWorkerThreads));
        regionTimeoutMs = Math.max(1000L, getLong(kv, "threading.regionTimeoutMs", regionTimeoutMs));
        nativeBackendEnabled = getBool(kv, "native.nativeBackendEnabled", nativeBackendEnabled);
        if (kv.containsKey("entities.entityDenylist")) {
            entityDenylist = kv.get("entities.entityDenylist");
        }
        parsedDenylist = parseDenylist(entityDenylist);
    }

    public String toToml() {
        StringBuilder sb = new StringBuilder(1024);
        sb.append("# MultiForge 1.16.5 Configuration\n\n");
        sb.append("[general]\n");
        sb.append("enabled = ").append(enabled).append("\n\n");

        sb.append("[explosions]\n");
        sb.append("# Parallelize 16x16x16 explosion raymarching across compute threads\n");
        sb.append("parallelExplosions = ").append(parallelExplosions).append("\n");
        sb.append("# Parallelize entity exposure checks for >= 16 entities in blast radius\n");
        sb.append("parallelExplosionExposure = ").append(parallelExplosionExposure).append("\n\n");

        sb.append("[entities]\n");
        sb.append("# Tick vanilla entities zone by zone in parallel. Entities of other mods stay on the server thread.\n");
        sb.append("regionParallelEntities = ").append(regionParallelEntities).append("\n");
        sb.append("# Minimum safe entities in active regions before dispatching worker threads\n");
        sb.append("entityParallelThreshold = ").append(entityParallelThreshold).append("\n");
        sb.append("# Also tick vanilla mobs and their AI in parallel\n");
        sb.append("parallelMobTicking = ").append(parallelMobTicking).append("\n");
        sb.append("# Comma-separated entity registry IDs never ticked off-thread\n");
        sb.append("entityDenylist = \"").append(entityDenylist).append("\"\n\n");

        sb.append("[blockEntities]\n");
        sb.append("# Tick vanilla block entities zone by zone. Off: with thousands of hoppers it measured\n");
        sb.append("# slower than the server thread, because each tick is too small to repay the hand-off.\n");
        sb.append("parallelBlockEntities = ").append(parallelBlockEntities).append("\n");
        sb.append("blockEntityParallelThreshold = ").append(blockEntityParallelThreshold).append("\n\n");

        sb.append("[chunks]\n");
        sb.append("# Lock-free loaded-chunk fast path for MultiForge worker threads\n");
        sb.append("chunkFastPath = ").append(chunkFastPath).append("\n\n");

        sb.append("[threading]\n");
        sb.append("# Uncap vanilla Util background worker pool (vanilla hardcodes max 7 threads)\n");
        sb.append("unlockBackgroundThreads = ").append(unlockBackgroundThreads).append("\n");
        sb.append("# 0 = auto (min(cores - 1, 24))\n");
        sb.append("backgroundThreads = ").append(backgroundThreads).append("\n");
        sb.append("# 0 = auto (availableProcessors)\n");
        sb.append("computeWorkerThreads = ").append(computeWorkerThreads).append("\n");
        sb.append("# Circuit breaker timeout (ms) preventing ServerHangWatchdog deadlocks\n");
        sb.append("regionTimeoutMs = ").append(regionTimeoutMs).append("\n\n");

        sb.append("[zones]\n");
        sb.append("# Threads that tick zones; 0 = auto (cores - 1)\n");
        sb.append("zoneThreads = ").append(zoneThreads).append("\n");
        sb.append("# Side of a zone in chunks (2-32). Zones that tick together are this far apart.\n");
        sb.append("zoneChunks = ").append(zoneChunks).append("\n");
        sb.append("# A player's view of entities is redone after moving this far; 0 = every movement packet\n");
        sb.append("trackingStepBlocks = ").append(trackingStepBlocks).append("\n");
        sb.append("# Work expected to take less than this stays on the server thread\n");
        sb.append("minParallelMillis = ").append(minParallelMillis).append("\n\n");

        sb.append("[native]\n");
        sb.append("# Use Java 21 Panama FFM AVX2/OpenMP backend when available; auto-falls back to JavaParallelBackend\n");
        sb.append("nativeBackendEnabled = ").append(nativeBackendEnabled).append("\n");
        return sb.toString();
    }

    private static String stripComment(String s) {
        boolean inQuotes = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') inQuotes = !inQuotes;
            if (c == '#' && !inQuotes) return s.substring(0, i);
        }
        return s;
    }

    private static double getDouble(Map<String, String> kv, String key, double def) {
        String v = kv.get(key);
        if (v == null) return def;
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static boolean getBool(Map<String, String> kv, String key, boolean def) {
        String v = kv.get(key);
        if (v == null) return def;
        if ("true".equalsIgnoreCase(v)) return true;
        if ("false".equalsIgnoreCase(v)) return false;
        return def;
    }

    private static int getInt(Map<String, String> kv, String key, int def) {
        String v = kv.get(key);
        if (v == null) return def;
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static long getLong(Map<String, String> kv, String key, long def) {
        String v = kv.get(key);
        if (v == null) return def;
        try {
            return Long.parseLong(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }


}
