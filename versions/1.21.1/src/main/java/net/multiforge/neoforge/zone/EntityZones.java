package net.multiforge.neoforge.zone;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.entity.EntityTickList;
import net.multiforge.core.region.ZoneGrid;
import net.multiforge.core.scheduler.CostEstimate;
import net.multiforge.core.scheduler.ZoneGuard;
import net.multiforge.modern.ModernEngine;
import net.multiforge.modern.ModernSettings;
import net.neoforged.neoforge.entity.PartEntity;

/** Ticks the vanilla entities of one level zone by zone, zones that do not touch in parallel. */
public final class EntityZones {

    public static final AtomicLong PARALLEL = new AtomicLong();
    public static final AtomicLong SERIAL = new AtomicLong();
    public static final AtomicLong ERRORS = new AtomicLong();

    private static final Map<ServerLevel, CostEstimate> COSTS = new WeakHashMap<>();

    private EntityZones() {
    }

    /** Stands in for {@code entityTickList.forEach(ticker)}. */
    public static void tick(ServerLevel level, EntityTickList list, Consumer<Entity> ticker) {
        ModernSettings settings = ModernEngine.get().settings();
        if (!settings.enabled || !settings.parallelEntities) {
            list.forEach(ticker);
            return;
        }
        List<Entity> vanilla = new ArrayList<>();
        list.forEach(entity -> {
            if (eligible(entity) && !ModBlocks.touches(level, entity)) {
                vanilla.add(entity);
            } else {
                SERIAL.incrementAndGet();
                ticker.accept(entity);
            }
        });

        CostEstimate cost = COSTS.computeIfAbsent(level, k -> new CostEstimate());
        if (ModernEngine.get().executor().zonePool() == null
                || !cost.worthSplitting(vanilla.size(), settings.minParallelMillis)) {
            serial(vanilla, ticker, cost);
            return;
        }
        List<List<List<Entity>>> phases = ZoneGrid.partition(vanilla,
            e -> Mth.floor(e.getX()) >> 4, e -> Mth.floor(e.getZ()) >> 4, settings.zoneChunks);
        for (List<List<Entity>> zones : phases) {
            if (zones.size() < 2) {
                for (List<Entity> zone : zones) {
                    serial(zone, ticker, cost);
                }
            } else {
                parallel(zones, ticker, cost);
            }
        }
    }

    private static void serial(List<Entity> entities, Consumer<Entity> ticker, CostEstimate cost) {
        long start = System.nanoTime();
        for (Entity entity : entities) {
            ticker.accept(entity);
        }
        SERIAL.addAndGet(entities.size());
        cost.record(entities.size(), System.nanoTime() - start);
    }

    private static void parallel(List<List<Entity>> zones, Consumer<Entity> ticker, CostEstimate cost) {
        ZoneGuard guard = ZoneGuard.get();
        List<Runnable> tasks = new ArrayList<>(zones.size());
        for (List<Entity> zone : zones) {
            tasks.add(() -> {
                long start = System.nanoTime();
                for (Entity entity : zone) {
                    try {
                        ticker.accept(entity);
                    } catch (Throwable t) {
                        ERRORS.incrementAndGet();
                        ModernEngine.get().executor().handleWorkerException("Tick of " + entity, t);
                    } finally {
                        guard.releaseAll();
                    }
                    guard.safepoint();
                }
                PARALLEL.addAndGet(zone.size());
                cost.record(zone.size(), System.nanoTime() - start);
            });
        }
        guard.run(tasks, ModernEngine.get().executor().zonePool());
    }

    /** Mods' entities, players, anything ridden or riding, and vanilla types with shared state stay put. */
    private static boolean eligible(Entity entity) {
        if (entity instanceof Player || entity instanceof PartEntity<?> || entity.isPassenger() || entity.isVehicle()) {
            return false;
        }
        EntityType<?> type = entity.getType();
        if (!"minecraft".equals(BuiltInRegistries.ENTITY_TYPE.getKey(type).getNamespace())) {
            return false;
        }
        return type != EntityType.VILLAGER && type != EntityType.WANDERING_TRADER && type != EntityType.BEE
            && type != EntityType.ENDER_DRAGON && type != EntityType.WITHER && type != EntityType.ENDER_PEARL
            && type != EntityType.FISHING_BOBBER;
    }

    /** Lists and maps of an entity section, safe to read while another worker moves an entity. */
    public static <T> List<T> concurrentList() {
        return new CopyOnWriteArrayList<>();
    }

    public static <K, V> Map<K, V> concurrentMap() {
        return new ConcurrentHashMap<>();
    }
}
