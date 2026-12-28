package net.multiforge.forge;

import net.minecraft.util.DamageSource;
import net.minecraft.entity.LivingEntity;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import net.minecraft.entity.Entity;
import net.minecraft.world.server.ServerWorld;
import net.multiforge.core.scheduler.ZoneGuard;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ClassInheritanceMultiMap;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

/**
 * Minecraft side of {@link net.multiforge.core.scheduler.ZoneGuard}.
 */
public final class ZoneHooks {

    private static final Field MULTIMAP_BY_CLASS;
    private static final Field MULTIMAP_BASE;
    private static final Field MULTIMAP_ALL;

    static {
        try {
            MULTIMAP_BY_CLASS = field("field_180218_a");
            MULTIMAP_BASE = field("field_180217_c");
            MULTIMAP_ALL = field("field_181745_e");
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private ZoneHooks() {
    }

    private static Field field(String name) throws ReflectiveOperationException {
        Field f = ClassInheritanceMultiMap.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    /**
     * Chunk entity lists are searched by neighbouring zones while their own zone changes them, so
     * they become copy-on-write. Vanilla also fills the class map lazily from a reading thread.
     */
    public static void makeConcurrent(Object multimap) {
        try {
            Map<Class<?>, List<Object>> byClass = new ClassMap();
            List<Object> all = new CopyOnWriteArrayList<>();
            byClass.put((Class<?>) MULTIMAP_BASE.get(multimap), all);
            MULTIMAP_BY_CLASS.set(multimap, byClass);
            MULTIMAP_ALL.set(multimap, all);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Vanilla builds the list of a class on first query; it has to be copy-on-write as well. */
    private static final class ClassMap extends ConcurrentHashMap<Class<?>, List<Object>> {
        @Override
        public List<Object> computeIfAbsent(Class<?> key, Function<? super Class<?>, ? extends List<Object>> build) {
            // Every entity search by class comes through here, from all zones at once, and
            // computeIfAbsent may lock even when the list is already there.
            List<Object> present = get(key);
            return present != null ? present
                : super.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>(build.apply(k)));
        }
    }

    /** Lambdas may not live in a mixin: Mixin 0.8.4 cannot read JDK classes on Java 21. */
    public static void dieOnMain(LivingEntity entity, DamageSource source) {
        ZoneGuard.get().runOnMain(() -> {
            entity.func_70645_a(source);
            return null;
        });
    }

    public static Entity changeDimensionOnMain(Entity entity, ServerWorld target) {
        return ZoneGuard.get().runOnMain(() -> entity.func_241206_a_(target));
    }

    /** Vanilla hides every block entity from threads that do not own the world. */
    public static TileEntity tileEntity(World world, BlockPos pos) {
        if (World.func_189509_E(pos)) {
            return null;
        }
        Chunk chunk = world.func_175726_f(pos);
        // The common case is a plain read. A chunk's map only changes under the world lock, and
        // zones running together never share a chunk.
        TileEntity present = chunk.func_177434_r().get(pos);
        if (present != null && !present.func_145837_r()) {
            return present;
        }
        ZoneGuard guard = ZoneGuard.get();
        guard.lock();
        try {
            return chunk.func_177424_a(pos, Chunk.CreateEntityType.IMMEDIATE);
        } finally {
            guard.unlock();
        }
    }
}
