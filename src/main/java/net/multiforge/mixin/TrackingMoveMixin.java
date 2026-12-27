package net.multiforge.mixin;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectCollection;
import it.unimi.dsi.fastutil.objects.ObjectLists;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.world.server.ChunkManager;
import net.multiforge.forge.MultiForgeEngine;
import net.multiforge.core.TrackingGate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** A player that barely moved keeps its view of the entities; see {@link TrackingGate}. */
@Mixin(value = ChunkManager.class, remap = false)
public abstract class TrackingMoveMixin {

    @Unique
    private final TrackingGate multiforge$gate = new TrackingGate();

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Redirect(method = "func_219183_a(Lnet/minecraft/entity/player/ServerPlayerEntity;)V", at = @At(value = "INVOKE",
        target = "Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;values()Lit/unimi/dsi/fastutil/objects/ObjectCollection;",
        remap = false), remap = false)
    private ObjectCollection multiforge$trackedEntities(Int2ObjectMap map, ServerPlayerEntity player) {
        boolean due = !MultiForgeEngine.get().config().enabled
            || multiforge$gate.due(player, player.func_226277_ct_(), player.func_226278_cu_(), player.func_226281_cx_(), MultiForgeEngine.get().config().trackingStepBlocks);
        return due ? map.values() : ObjectLists.emptyList();
    }
}
