package net.multiforge.core;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Decides when a moving player's view of every entity has to be worked out again.
 *
 * <p>The game does it for every movement packet: with 40 players and 3000 entities that is over two
 * million checks a second. Here it waits until the player has moved a few blocks, changed chunk or
 * let {@value #MAX_SKIPS} packets go by. Entities that move are still updated by the server tick.
 * Used from the server thread only.
 */
public final class TrackingGate {

    static final int MAX_SKIPS = 20;

    private final Map<Object, double[]> last = new WeakHashMap<>();

    public boolean due(Object player, double x, double y, double z, double step) {
        if (step <= 0) {
            return true;
        }
        double chunkX = Math.floor(x / 16.0);
        double chunkZ = Math.floor(z / 16.0);
        // Entities compare by id, and a respawned player keeps the id of the old one.
        double identity = System.identityHashCode(player);
        double[] seen = last.get(player);
        if (seen != null && seen[6] == identity && seen[3] == chunkX && seen[4] == chunkZ) {
            double dx = x - seen[0];
            double dy = y - seen[1];
            double dz = z - seen[2];
            if (dx * dx + dy * dy + dz * dz < step * step && ++seen[5] < MAX_SKIPS) {
                return false;
            }
        }
        last.put(player, new double[] {x, y, z, chunkX, chunkZ, 0, identity});
        return true;
    }
}
