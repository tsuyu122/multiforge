package net.multiforge.forge;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.tileentity.ITickableTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.vector.Vector3d;
import net.minecraft.world.Explosion;
import net.minecraft.world.ExplosionContext;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.IChunk;
import net.minecraft.world.server.ChunkHolder;
import net.minecraft.world.server.ServerChunkProvider;
import net.minecraft.world.server.ServerWorld;
import net.multiforge.core.region.ZoneGrid;
import net.multiforge.core.scheduler.AdaptiveTickExecutor;
import net.multiforge.core.scheduler.CostEstimate;
import net.multiforge.core.scheduler.ZoneGuard;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Reflection-cached helper hooks invoked by thin Mixin entrypoints so SpongePowered Mixin
 * 0.8.4 (ASM 9.1) never parses JDK-typed @Shadow/@Unique descriptors under Java 21.
 */
public final class MultiForgeHooks {

    private static final Logger LOGGER = LogManager.getLogger("MultiForge");

    // --- ServerWorld reflection handles ---
    private static final Field SW_NAVIGATIONS;
    private static final Field SW_ENTITIES_TO_ADD;
    private static final Field SW_ENTITIES_BY_ID;
    private static final Field SW_SERVER;
    private static final Method SW_REMOVE_FROM_CHUNK;

    // --- ServerChunkProvider reflection handles ---
    private static final Field SCP_MAIN_THREAD;
    private static final Method SCP_GET_HOLDER;

    // --- Explosion reflection handles ---
    private static final Field EXP_WORLD;
    private static final Field EXP_X;
    private static final Field EXP_Y;
    private static final Field EXP_Z;
    private static final Field EXP_RADIUS;
    private static final Field EXP_CONTEXT;

    static {
        try {
            SW_NAVIGATIONS = ServerWorld.class.getDeclaredField("field_217495_I");
            SW_NAVIGATIONS.setAccessible(true);
            SW_ENTITIES_TO_ADD = ServerWorld.class.getDeclaredField("field_217499_z");
            SW_ENTITIES_TO_ADD.setAccessible(true);
            SW_ENTITIES_BY_ID = ServerWorld.class.getDeclaredField("field_217498_x");
            SW_ENTITIES_BY_ID.setAccessible(true);
            SW_SERVER = ServerWorld.class.getDeclaredField("field_73061_a");
            SW_SERVER.setAccessible(true);
            SW_REMOVE_FROM_CHUNK = ServerWorld.class.getDeclaredMethod("func_217454_n", Entity.class);
            SW_REMOVE_FROM_CHUNK.setAccessible(true);

            SCP_MAIN_THREAD = ServerChunkProvider.class.getDeclaredField("field_217241_g");
            SCP_MAIN_THREAD.setAccessible(true);
            SCP_GET_HOLDER = ServerChunkProvider.class.getDeclaredMethod("func_217213_a", long.class);
            SCP_GET_HOLDER.setAccessible(true);

            EXP_WORLD = Explosion.class.getDeclaredField("field_77287_j");
            EXP_WORLD.setAccessible(true);
            EXP_X = Explosion.class.getDeclaredField("field_77284_b");
            EXP_X.setAccessible(true);
            EXP_Y = Explosion.class.getDeclaredField("field_77285_c");
            EXP_Y.setAccessible(true);
            EXP_Z = Explosion.class.getDeclaredField("field_77282_d");
            EXP_Z.setAccessible(true);
            EXP_RADIUS = Explosion.class.getDeclaredField("field_77280_f");
            EXP_RADIUS.setAccessible(true);
            EXP_CONTEXT = Explosion.class.getDeclaredField("field_234893_k_");
            EXP_CONTEXT.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static final Map<ServerWorld, EntityBuffer> WORLD_BUFFERS =
        Collections.synchronizedMap(new IdentityHashMap<>());
    private static final ThreadLocal<IChunk> FAST_PATH_RESULT = new ThreadLocal<>();
    private static final AtomicBoolean CHUNK_LOOKUP_ERROR_LOGGED = new AtomicBoolean();
    private static final ThreadLocal<Boolean> BYPASS_BUFFER = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private MultiForgeHooks() {
    }

    public static void initServerWorld(ServerWorld world) {
        try {
            SW_NAVIGATIONS.set(world, ConcurrentHashMap.newKeySet());
            SW_ENTITIES_TO_ADD.set(world, new ConcurrentLinkedQueue<Entity>());
        } catch (Throwable t) {
            LOGGER.warn("[MultiForge] Could not swap ServerWorld collections cleanly: {}", t.toString());
        }
    }

    public static void forgetServerWorld(ServerWorld world) {
        WORLD_BUFFERS.remove(world);
        BLOCK_BUFFERS.remove(world);
    }

    /** Zones and thread batches of the last parallel tick, by dimension, for the admin command. */
    public static Map<String, String> zoneReport() {
        Map<String, String> report = new java.util.TreeMap<>();
        synchronized (WORLD_BUFFERS) {
            for (Map.Entry<ServerWorld, EntityBuffer> e : WORLD_BUFFERS.entrySet()) {
                EntityBuffer buf = e.getValue();
                report.put(e.getKey().func_234923_W_().func_240901_a_().toString(),
                    buf.lastZones + " zones, largest " + buf.lastLargestZone + " entities, "
                        + buf.lastEligible + " eligible entities");
            }
        }
        return report;
    }

    public static boolean tryBufferEntityTick(ServerWorld world, Entity entity) {
        if (BYPASS_BUFFER.get() || AdaptiveTickExecutor.isWorkerThread()) {
            return false;
        }
        MultiForgeEngine engine = MultiForgeEngine.get();
        if (engine.isRegionParallelEligible(entity)) {
            EntityBuffer buf = WORLD_BUFFERS.get(world);
            if (buf == null) {
                buf = new EntityBuffer();
                WORLD_BUFFERS.put(world, buf);
            }
            buf.eligible++;
            // Deferring changes the order vanilla ticks in (TNT cannons depend on it), so only
            // do it once the previous tick had enough entities to be worth splitting.
            if (buf.lastEligible >= engine.config().entityParallelThreshold) {
                buf.entities.add(entity);
                return true;
            }
        }
        engine.metrics().addSequentialEntityTicks(1L);
        return false;
    }

    @SuppressWarnings("unchecked")
    public static void flushServerWorld(ServerWorld world) {
        EntityBuffer buf = WORLD_BUFFERS.get(world);
        if (buf == null) {
            return;
        }
        buf.lastEligible = buf.eligible;
        buf.eligible = 0;
        if (buf.entities.isEmpty()) {
            buf.lastZones = 0;
            buf.lastLargestZone = 0;
            return;
        }
        List<Entity> buffered = buf.entities;
        Consumer<Entity> tickConsumer = e -> {
            Boolean prev = BYPASS_BUFFER.get();
            BYPASS_BUFFER.set(Boolean.TRUE);
            try {
                world.func_217479_a(e);
            } finally {
                BYPASS_BUFFER.set(prev);
            }
        };

        try {
            flushBufferedEntities(world, buf, buffered, tickConsumer);

            Int2ObjectMap<Entity> entitiesById = (Int2ObjectMap<Entity>) SW_ENTITIES_BY_ID.get(world);
            for (int i = 0; i < buffered.size(); i++) {
                Entity e = buffered.get(i);
                if (e.field_70128_L) {
                    SW_REMOVE_FROM_CHUNK.invoke(world, e);
                    entitiesById.remove(e.func_145782_y());
                    world.removeEntityComplete(e, e instanceof ServerPlayerEntity);
                }
            }
        } catch (Throwable t) {
            MultiForgeEngine.get().metrics().incWorkerErrors();
            LOGGER.error("[MultiForge] Error flushing region entities:", t);
        } finally {
            buffered.clear();
        }
    }

    public static boolean tryWorkerChunkFastPath(
        ServerChunkProvider scp,
        int chunkX,
        int chunkZ,
        ChunkStatus requiredStatus,
        boolean load
    ) {
        try {
            Thread mainThread = (Thread) SCP_MAIN_THREAD.get(scp);
            if (Thread.currentThread() == mainThread) {
                return false;
            }
            if (!AdaptiveTickExecutor.isWorkerThread()) {
                return false;
            }
            MultiForgeEngine engine = MultiForgeEngine.get();
            if (!ZoneGuard.inZone() && (!engine.config().enabled || !engine.config().chunkFastPath)) {
                return false;
            }
            ChunkHolder holder = (ChunkHolder) SCP_GET_HOLDER.invoke(scp, ChunkPos.func_77272_a(chunkX, chunkZ));
            if (holder != null) {
                Chunk ticking = holder.func_219298_c();
                if (ticking != null) {

                    FAST_PATH_RESULT.set(ticking);
                    return true;
                }
                IChunk last = holder.func_219287_e();
                if (last instanceof Chunk) {

                    FAST_PATH_RESULT.set(last);
                    return true;
                }
            }
            if (!load) {
                FAST_PATH_RESULT.set(null);
                return true;
            }
        } catch (Throwable t) {
            // Falls through to the slow path. This can run very often, so log only the first one.
            MultiForgeEngine.get().metrics().incChunkLookupErrors();
            if (CHUNK_LOOKUP_ERROR_LOGGED.compareAndSet(false, true)) {
                LOGGER.warn("[MultiForge] Worker chunk lookup failed; later failures are only counted "
                    + "(ChunkLookupErrors in /multiforge status)", t);
            }
        }
        if (ZoneGuard.inZone()) {
            // Not loaded: only the server thread can load it, with the other zones parked.
            FAST_PATH_RESULT.set(ZoneGuard.get().runOnMain(
                () -> scp.func_212849_a_(chunkX, chunkZ, requiredStatus, load)));
            return true;
        }
        return false;
    }

    /** The loaded chunk, or null; safe to call from a zone worker. */
    public static Chunk loadedChunk(ServerChunkProvider scp, int chunkX, int chunkZ) {
        try {
            ChunkHolder holder = (ChunkHolder) SCP_GET_HOLDER.invoke(scp, ChunkPos.func_77272_a(chunkX, chunkZ));
            if (holder == null) {
                return null;
            }
            Chunk ticking = holder.func_219298_c();
            if (ticking != null) {
                return ticking;
            }
            IChunk last = holder.func_219287_e();
            return last instanceof Chunk ? (Chunk) last : null;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    public static IChunk consumeFastPathResult() {
        IChunk res = FAST_PATH_RESULT.get();
        FAST_PATH_RESULT.remove();
        return res;
    }

    private static final ThreadLocal<Set<BlockPos>> PENDING_BLOCKS = new ThreadLocal<>();

    /** Runs the block raymarch in parallel, if it can; vanilla does it otherwise. */
    public static void beforeExplosion(Explosion self) {
        if (ZoneGuard.inZone()) {
            return;
        }
        ExposureCache.end();
        PENDING_BLOCKS.remove();
        try {
            World world = (World) EXP_WORLD.get(self);
            float radius = EXP_RADIUS.getFloat(self);
            MultiForgeEngine engine = MultiForgeEngine.get();
            if (!engine.shouldParallelizeExplosion(world, radius)) {
                return;
            }
            long start = System.nanoTime();
            Set<BlockPos> blocks = ExplosionKernel.collect(
                self, world, (ExplosionContext) EXP_CONTEXT.get(self),
                EXP_X.getDouble(self), EXP_Y.getDouble(self), EXP_Z.getDouble(self), radius,
                explosionPump(world));
            if (blocks != null) {
                PENDING_BLOCKS.set(blocks);
                engine.metrics().incParallelExplosions();
                engine.metrics().addExplosionNanos(System.nanoTime() - start);
            }
        } catch (Throwable t) {
            MultiForgeEngine.get().metrics().incWorkerErrors();
            LOGGER.error("[MultiForge] Parallel explosion failed, falling back to vanilla:", t);
        }
    }

    /** Zero rays for vanilla when the blocks are already known. */
    public static int rayCount(int vanilla) {
        return PENDING_BLOCKS.get() == null ? vanilla : 0;
    }

    public static Collection<?> takeBlocks(Collection<?> vanilla) {
        Set<BlockPos> blocks = PENDING_BLOCKS.get();
        if (blocks == null) {
            return vanilla;
        }
        PENDING_BLOCKS.remove();
        return blocks;
    }

    public static void watchEntities(Explosion self, List<Entity> entities) {
        if (ZoneGuard.inZone()) {
            return;
        }
        try {
            World world = (World) EXP_WORLD.get(self);
            float radius = EXP_RADIUS.getFloat(self);
            MultiForgeEngine engine = MultiForgeEngine.get();
            if (engine.config().parallelExplosionExposure && engine.shouldParallelizeExplosion(world, radius)) {
                Vector3d centre = new Vector3d(EXP_X.getDouble(self), EXP_Y.getDouble(self), EXP_Z.getDouble(self));
                ExposureCache.begin(world, centre, radius * 2.0f, entities);
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void afterExplosion() {
        if (ZoneGuard.inZone()) {
            return;
        }
        ExposureCache.end();
    }

    public static float cachedExposure(Vector3d centre, Entity entity) {
        if (ZoneGuard.inZone()) {
            return Float.NaN;
        }
        return ExposureCache.lookup(centre, entity);
    }

    /** Explosion workers only read the world, so pending tasks wait unless a worker is stuck. */
    static BooleanSupplier explosionPump(World world) {
        return world instanceof ServerWorld
            ? AdaptiveTickExecutor.afterStall(() -> ((ServerWorld) world).func_72863_F().func_217234_d(), 20L)
            : null;
    }

    private static void flushBufferedEntities(
        ServerWorld world,
        EntityBuffer buf,
        List<Entity> buffered,
        Consumer<Entity> consumer
    ) {
        int count = buffered.size();
        MultiForgeEngine engine = MultiForgeEngine.get();
        buf.lastZones = 0;
        buf.lastLargestZone = 0;

        if (count >= engine.config().entityParallelThreshold
            && buf.cost.worthSplitting(count, engine.config().minParallelMillis)) {
            List<List<List<Entity>>> phases = ZoneGrid.partition(
                buffered,
                e -> MathHelper.func_76128_c(e.func_226277_ct_()) >> 4,
                e -> MathHelper.func_76128_c(e.func_226281_cx_()) >> 4,
                engine.config().zoneChunks);
            for (List<List<Entity>> zones : phases) {
                buf.lastZones += zones.size();
                for (List<Entity> zone : zones) {
                    buf.lastLargestZone = Math.max(buf.lastLargestZone, zone.size());
                }
            }
            if (buf.lastZones > 1) {
                for (List<List<Entity>> zones : phases) {
                    int items = 0;
                    for (List<Entity> zone : zones) {
                        items += zone.size();
                    }
                    if (zones.size() < 2) {
                        engine.metrics().addSequentialEntityTicks(items);
                    } else {
                        engine.metrics().addParallelEntityTicks(items);
                    }
                    runZones(zones, buf.cost, e -> {
                        if (!e.field_70128_L) {
                            world.func_217390_a(consumer, e);
                        }
                    });
                }
                return;
            }
        }

        engine.metrics().addSequentialEntityTicks(count);
        long start = System.nanoTime();
        for (int i = 0; i < count; i++) {
            Entity e = buffered.get(i);
            if (!e.field_70128_L) {
                world.func_217390_a(consumer, e);
            }
        }
        buf.cost.record(count, System.nanoTime() - start);
    }

    /**
     * Ticks zones that are far enough apart to run together. A failing object is logged and
     * skipped; it does not take the rest of its zone with it.
     */
    private static <T> void runZones(List<List<T>> zones, CostEstimate cost, Consumer<T> tick) {
        if (zones.size() < 2) {
            long start = System.nanoTime();
            long items = 0L;
            for (List<T> zone : zones) {
                for (T item : zone) {
                    tick.accept(item);
                    items++;
                }
            }
            cost.record(items, System.nanoTime() - start);
            return;
        }
        MultiForgeEngine engine = MultiForgeEngine.get();
        ZoneGuard guard = ZoneGuard.get();
        List<Runnable> tasks = new ArrayList<>(zones.size());
        for (List<T> zone : zones) {
            tasks.add(() -> {
                long start = System.nanoTime();
                for (int i = 0; i < zone.size(); i++) {
                    T item = zone.get(i);
                    try {
                        tick.accept(item);
                    } catch (Throwable t) {
                        engine.executor().handleWorkerException("Tick of " + item, t);
                    } finally {
                        guard.releaseAll();
                    }
                    guard.safepoint();
                }
                cost.record(zone.size(), System.nanoTime() - start);
            });
        }
        guard.run(tasks, engine.executor().zonePool());
    }

    private static final Map<World, BlockBuffer> BLOCK_BUFFERS =
        Collections.synchronizedMap(new IdentityHashMap<>());

    /** Called instead of a block entity's tick; true if it was postponed or already ticked. */
    private static boolean tryBufferBlockEntity(World world, ITickableTileEntity ticking) {
        MultiForgeEngine engine = MultiForgeEngine.get();
        if (!(world instanceof ServerWorld) || !engine.config().enabled || !engine.config().parallelBlockEntities
            || !(ticking instanceof TileEntity)) {
            return false;
        }
        TileEntity tile = (TileEntity) ticking;
        ResourceLocation type = tile.func_200662_C().getRegistryName();
        // Other mods' machines may share anything at all. Bee hives move bees through points of
        // interest, and end gateways teleport.
        if (type == null || !"minecraft".equals(type.func_110624_b())
            || "beehive".equals(type.func_110623_a()) || "end_gateway".equals(type.func_110623_a())) {
            return false;
        }
        BlockBuffer buf = BLOCK_BUFFERS.computeIfAbsent(world, w -> new BlockBuffer());
        buf.eligible++;
        if (buf.lastEligible < engine.config().blockEntityParallelThreshold
            || !buf.cost.worthSplitting(buf.lastEligible, engine.config().minParallelMillis)) {
            // Time one tick in 64 so that the estimate follows the load while running serially.
            if ((buf.eligible & 63) != 0) {
                return false;
            }
            long start = System.nanoTime();
            ticking.func_73660_a();
            buf.cost.record(1L, System.nanoTime() - start);
            return true;
        }
        buf.tiles.add(tile);
        return true;
    }

    public static void tickBlockEntity(World world, ITickableTileEntity ticking) {
        if (!tryBufferBlockEntity(world, ticking)) {
            ticking.func_73660_a();
        }
    }

    /** Runs the postponed block entity ticks, zone by zone. */
    public static void flushBlockEntities(World world) {
        BlockBuffer buf = BLOCK_BUFFERS.get(world);
        if (buf == null) {
            return;
        }
        buf.lastEligible = buf.eligible;
        buf.eligible = 0;
        if (buf.tiles.isEmpty()) {
            return;
        }
        MultiForgeEngine engine = MultiForgeEngine.get();
        List<List<List<TileEntity>>> phases = ZoneGrid.partition(
            buf.tiles,
            tile -> tile.func_174877_v().func_177958_n() >> 4,
            tile -> tile.func_174877_v().func_177952_p() >> 4,
            engine.config().zoneChunks);
        try {
            for (List<List<TileEntity>> zones : phases) {
                runZones(zones, buf.cost, tile -> {
                    if (!tile.func_145837_r()) {
                        ((ITickableTileEntity) tile).func_73660_a();
                        tile.func_222814_r();
                    }
                });
            }
            engine.metrics().addParallelBlockEntityTicks(buf.tiles.size());
        } finally {
            buf.tiles.clear();
        }
    }

    private static final class BlockBuffer {
        final List<TileEntity> tiles = new ArrayList<>();
        final CostEstimate cost = new CostEstimate();
        int eligible;
        int lastEligible;
    }

    private static final class EntityBuffer {
        final List<Entity> entities = new ArrayList<>();
        final CostEstimate cost = new CostEstimate();
        /** Eligible entities seen this tick and in the previous one. */
        int eligible;
        int lastEligible;
        int lastZones;
        int lastLargestZone;
    }
}
