package net.multiforge.core.region;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * Cuts the loaded world into square zones of a few chunks and colours them like a 2x2
 * checkerboard. Zones of one colour are a whole zone apart, so they can tick at the same time;
 * the four colours run one after another. Nothing is left over on a border to run alone.
 */
public final class ZoneGrid {

    public static final int PHASES = 4;

    private ZoneGrid() {
    }

    public static int phaseOf(int chunkX, int chunkZ, int zoneChunks) {
        return (Math.floorDiv(chunkX, zoneChunks) & 1) | ((Math.floorDiv(chunkZ, zoneChunks) & 1) << 1);
    }

    /**
     * @return one list of zones per phase, each zone holding its items in their original order;
     *         the busiest zone of a phase comes first so that it starts first
     */
    public static <T> List<List<List<T>>> partition(
        List<T> items, ToIntFunction<T> chunkX, ToIntFunction<T> chunkZ, int zoneChunks
    ) {
        List<Map<Long, List<T>>> byPhase = new ArrayList<>(PHASES);
        for (int i = 0; i < PHASES; i++) {
            byPhase.add(new LinkedHashMap<>());
        }
        for (int i = 0, n = items.size(); i < n; i++) {
            T item = items.get(i);
            int cx = chunkX.applyAsInt(item);
            int cz = chunkZ.applyAsInt(item);
            long key = ((long) Math.floorDiv(cx, zoneChunks) << 32) | (Math.floorDiv(cz, zoneChunks) & 0xffffffffL);
            byPhase.get(phaseOf(cx, cz, zoneChunks)).computeIfAbsent(key, k -> new ArrayList<>()).add(item);
        }
        List<List<List<T>>> phases = new ArrayList<>(PHASES);
        for (Map<Long, List<T>> zones : byPhase) {
            List<List<T>> sorted = new ArrayList<>(zones.values());
            sorted.sort((a, b) -> Integer.compare(b.size(), a.size()));
            phases.add(sorted);
        }
        return phases;
    }
}
