package net.multiforge.neoforge.mixin;

import java.util.List;
import java.util.Map;
import net.minecraft.util.ClassInstanceMultiMap;
import net.multiforge.neoforge.zone.EntityZones;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** An entity section's lists are searched while entities move in and out of them. */
@Mixin(ClassInstanceMultiMap.class)
public abstract class ZoneMultiMapMixin<T> {

    @Shadow
    @Final
    @Mutable
    private Map<Class<?>, List<T>> byClass;

    @Shadow
    @Final
    @Mutable
    private List<T> allInstances;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void multiforge$concurrent(CallbackInfo ci) {
        Map<Class<?>, List<T>> map = EntityZones.concurrentMap();
        List<T> all = EntityZones.concurrentList();
        this.byClass.forEach((type, list) -> map.put(type, all));
        this.allInstances = all;
        this.byClass = map;
    }

    /** The list built for a newly searched class must be a concurrent one too. */
    @Redirect(method = "find", at = @At(value = "INVOKE",
        target = "Ljava/util/Map;computeIfAbsent(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;"))
    @SuppressWarnings("unchecked")
    private Object multiforge$classList(Map<Class<?>, List<T>> map, Object type,
                                        java.util.function.Function<Class<?>, List<T>> factory) {
        return map.computeIfAbsent((Class<?>) type, key -> {
            List<T> list = EntityZones.concurrentList();
            list.addAll(factory.apply(key));
            return list;
        });
    }
}
