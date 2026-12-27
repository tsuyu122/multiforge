package net.multiforge.neoforge.mixin;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectCollection;
import it.unimi.dsi.fastutil.objects.ObjectLists;
import net.minecraft.server.level.ServerPlayer;
import net.multiforge.modern.ModernEngine;
import net.multiforge.core.TrackingGate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** A player that barely moved keeps its view of the entities; see {@link TrackingGate}. */
@Mixin(targets = "net.minecraft.server.level.ChunkMap")
public abstract class TrackingMoveMixin {

    @Unique
    private final TrackingGate multiforge$gate = new TrackingGate();

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Redirect(method = "move", at = @At(value = "INVOKE",
        target = "Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;values()Lit/unimi/dsi/fastutil/objects/ObjectCollection;",
        remap = false))
    private ObjectCollection multiforge$trackedEntities(Int2ObjectMap map, ServerPlayer player) {
        boolean due = !ModernEngine.get().settings().enabled
            || multiforge$gate.due(player, player.getX(), player.getY(), player.getZ(), ModernEngine.get().settings().trackingStepBlocks);
        return due ? map.values() : ObjectLists.emptyList();
    }
}
