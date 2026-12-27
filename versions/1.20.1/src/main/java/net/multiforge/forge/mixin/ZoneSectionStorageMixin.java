package net.multiforge.forge.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectFunction;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongAVLTreeSet;
import it.unimi.dsi.fastutil.longs.LongSortedSet;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Workers search sections while another one creates or drops a section. During a parallel tick
 * the set and map are copied, changed and swapped in, so a search keeps the one it started with.
 */
@Mixin(EntitySectionStorage.class)
public abstract class ZoneSectionStorageMixin {

    @Shadow
    @Final
    @Mutable
    private Long2ObjectMap<Object> sections;

    @Shadow
    @Final
    @Mutable
    private LongSortedSet sectionIds;

    @Redirect(method = "createSection", at = @At(value = "INVOKE",
        remap = false, target = "Lit/unimi/dsi/fastutil/longs/LongSortedSet;add(J)Z"))
    private boolean multiforge$addId(LongSortedSet set, long id) {
        if (!ZoneGuard.inZone()) {
            return set.add(id);
        }
        LongAVLTreeSet copy = new LongAVLTreeSet(this.sectionIds);
        boolean added = copy.add(id);
        this.sectionIds = copy;
        return added;
    }

    @Redirect(method = "getOrCreateSection", at = @At(value = "INVOKE",
        remap = false, target = "Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;computeIfAbsent(JLit/unimi/dsi/fastutil/longs/Long2ObjectFunction;)Ljava/lang/Object;"))
    private Object multiforge$create(Long2ObjectMap<Object> map, long id, Long2ObjectFunction<Object> factory) {
        if (!ZoneGuard.inZone() || map.containsKey(id)) {
            return map.computeIfAbsent(id, factory);
        }
        ZoneGuard.get().lock();
        try {
            Object present = this.sections.get(id);
            if (present != null) {
                return present;
            }
            Object created = factory.get(id);
            Long2ObjectOpenHashMap<Object> copy = new Long2ObjectOpenHashMap<>(this.sections);
            copy.put(id, created);
            this.sections = copy;
            return created;
        } finally {
            ZoneGuard.get().unlock();
        }
    }

    @Redirect(method = "remove", at = @At(value = "INVOKE",
        remap = false, target = "Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;remove(J)Ljava/lang/Object;"))
    private Object multiforge$removeSection(Long2ObjectMap<Object> map, long id) {
        if (!ZoneGuard.inZone()) {
            return map.remove(id);
        }
        Long2ObjectOpenHashMap<Object> copy = new Long2ObjectOpenHashMap<>(this.sections);
        Object removed = copy.remove(id);
        this.sections = copy;
        return removed;
    }

    @Redirect(method = "remove", at = @At(value = "INVOKE",
        remap = false, target = "Lit/unimi/dsi/fastutil/longs/LongSortedSet;remove(J)Z"))
    private boolean multiforge$removeId(LongSortedSet set, long id) {
        if (!ZoneGuard.inZone()) {
            return set.remove(id);
        }
        LongAVLTreeSet copy = new LongAVLTreeSet(this.sectionIds);
        boolean removed = copy.remove(id);
        this.sectionIds = copy;
        return removed;
    }
}
