package net.multiforge.test;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.block.Blocks;
import net.multiforge.modern.ModernEngine;
import net.multiforge.forge.zone.EntityZones;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Mobs on four platforms, ticked with the zones on and off in alternating windows of one server,
 * so both see the same world. Runs only with -Dmultiforge.load=&lt;mobs per platform&gt;.
 */
@GameTestHolder("multiforge")
@PrefixGameTestTemplate(false)
public final class ZoneLoadGameTest {

    private static final int[][] CENTRES = { { 480, 480 }, { -480, 480 }, { 480, -480 }, { -480, -480 } };
    private static final List<EntityType<? extends Mob>> MOBS = List.of(
        EntityType.ZOMBIE, EntityType.SKELETON, EntityType.COW, EntityType.SHEEP, EntityType.PIG,
        EntityType.CHICKEN, EntityType.SPIDER, EntityType.CREEPER, EntityType.IRON_GOLEM, EntityType.WOLF);
    private static final int WINDOW = 200;
    private static final int WINDOWS = 8;

    @GameTest(template = "empty", timeoutTicks = 4000, batch = "load")
    public static void zonesUnderLoad(GameTestHelper helper) {
        int perArea = Integer.getInteger("multiforge.load", 0);
        if (perArea == 0) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        for (int[] centre : CENTRES) {
            platform(level, centre[0], centre[1], perArea);
        }
        List<Double> on = new ArrayList<>();
        List<Double> off = new ArrayList<>();
        int settle = 200;
        for (int w = 0; w <= WINDOWS; w++) {
            int window = w;
            helper.runAtTickTime(settle + (long) w * WINDOW, () -> {
                if (window > 0) {
                    // The last 100 ticks of the window that just ended.
                    long[] times = level.getServer().tickTimes;
                    double mean = 0;
                    for (long t : times) {
                        mean += t / 1e6 / times.length;
                    }
                    boolean wasOn = (window - 1) % 4 == 1 || (window - 1) % 4 == 2;
                    (wasOn ? on : off).add(mean);
                    int entities = 0;
                    for (var ignored : level.getAllEntities()) {
                        entities++;
                    }
                    System.out.printf("LOAD window %d zones=%s %.2f ms | entities=%d parallel=%d serial=%d errors=%d%n",
                        window, wasOn, mean, entities, EntityZones.PARALLEL.get(), EntityZones.SERIAL.get(),
                        EntityZones.ERRORS.get());
                }
                // off, on, on, off, ... so that drift over time counts against both equally.
                ModernEngine.get().settings().parallelEntities = window % 4 == 1 || window % 4 == 2;
            });
        }
        helper.runAtTickTime(settle + (long) WINDOWS * WINDOW + 5, () -> {
            ModernEngine.get().settings().parallelEntities = true;
            double a = off.stream().mapToDouble(d -> d).sorted().skip((off.size() - 1) / 2).findFirst().orElse(0);
            double b = on.stream().mapToDouble(d -> d).sorted().skip((on.size() - 1) / 2).findFirst().orElse(0);
            System.out.printf("LOAD MEDIAN off %.2f ms | on %.2f ms | %.2fx%n", a, b, a / b);
            if (EntityZones.ERRORS.get() > 0) {
                helper.fail(EntityZones.ERRORS.get() + " errors in zone workers");
            } else if (EntityZones.PARALLEL.get() == 0) {
                helper.fail("nothing ticked in parallel");
            } else {
                helper.succeed();
            }
        });
    }

    private static void platform(ServerLevel level, int cx, int cz, int mobs) {
        for (int x = (cx - 64) >> 4; x <= (cx + 63) >> 4; x++) {
            for (int z = (cz - 64) >> 4; z <= (cz + 63) >> 4; z++) {
                level.setChunkForced(x, z, true);
            }
        }
        for (int x = -48; x < 48; x++) {
            for (int z = -48; z < 48; z++) {
                level.setBlock(new BlockPos(cx + x, 150, cz + z), Blocks.STONE.defaultBlockState(), 2);
                if (x == -48 || x == 47 || z == -48 || z == 47) {
                    for (int y = 151; y <= 153; y++) {
                        level.setBlock(new BlockPos(cx + x, y, cz + z), Blocks.GLASS.defaultBlockState(), 2);
                    }
                }
            }
        }
        for (int i = 0; i < mobs; i++) {
            BlockPos at = new BlockPos(cx - 40 + (i % 20) * 4, 151, cz - 40 + (i / 20) % 20 * 4);
            Mob mob = MOBS.get(i % MOBS.size()).create(level);
            if (mob != null) {
                mob.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.0f, 0.0f);
                mob.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.COMMAND, null, null);
                mob.setPersistenceRequired();
                level.addFreshEntity(mob);
            }
        }
    }
}
