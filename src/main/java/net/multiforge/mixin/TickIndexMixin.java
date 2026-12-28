package net.multiforge.mixin;

import java.util.Collection;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.util.math.MutableBoundingBox;
import net.minecraft.world.NextTickListEntry;
import net.minecraft.world.server.ServerTickList;
import net.multiforge.core.ColumnTreeSet;
import net.multiforge.forge.TickIndex;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Saving or unloading a chunk asks for the scheduled ticks inside it, and the game answers by walking
 * every pending tick of the world. Here the pending set is also filed by column.
 * {@code -Dmultiforge.tickIndex=false} turns it off; {@code -Dmultiforge.tickIndex.verify=true}
 * compares every answer with the walk.
 */
@Mixin(value = ServerTickList.class, remap = false)
public abstract class TickIndexMixin<T> {

    @Shadow(remap = false)
    @Final
    @Mutable
    private TreeSet<NextTickListEntry<T>> field_205375_e;

    @Shadow(remap = false)
    private List<NextTickListEntry<T>> func_223187_a(List<NextTickListEntry<T>> result,
            Collection<NextTickListEntry<T>> source, MutableBoundingBox box, boolean remove) {
        throw new AssertionError();
    }

    @Inject(method = "<init>", at = @At("RETURN"), remap = false)
    private void multiforge$index(CallbackInfo ci) {
        if (ColumnTreeSet.ENABLED) {
            field_205375_e = TickIndex.create();
        }
    }

    @Redirect(method = "func_205366_a(Lnet/minecraft/util/math/MutableBoundingBox;ZZ)Ljava/util/List;",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/server/ServerTickList;func_223187_a("
            + "Ljava/util/List;Ljava/util/Collection;Lnet/minecraft/util/math/MutableBoundingBox;Z)Ljava/util/List;"),
        remap = false)
    private List<NextTickListEntry<T>> multiforge$fromIndex(ServerTickList<T> self, List<NextTickListEntry<T>> result,
            Collection<NextTickListEntry<T>> source, MutableBoundingBox box, boolean remove) {
        if (source != field_205375_e || !(source instanceof ColumnTreeSet)) {
            return func_223187_a(result, source, box, remove);
        }
        ColumnTreeSet<NextTickListEntry<T>> index = (ColumnTreeSet<NextTickListEntry<T>>) field_205375_e;
        if (ColumnTreeSet.VERIFY && !index.agrees(func_223187_a(null, source, box, false),
                box.field_78897_a, box.field_78893_d, box.field_78896_c, box.field_78892_f)) {
            TickIndex.mismatch();
        }
        return index.take(result, box.field_78897_a, box.field_78893_d, box.field_78896_c, box.field_78892_f, remove);
    }
}
