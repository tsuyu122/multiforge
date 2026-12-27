package net.multiforge.forge.mixin;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Off the server thread vanilla queues the request for it and waits, which would never return
 * while the server thread waits for the workers. Loaded chunks are read directly; loading one is
 * handed to the server thread through the guard.
 */
@Mixin(ServerChunkCache.class)
public abstract class ZoneChunkCacheMixin {

    @Shadow
    private ChunkHolder getVisibleChunkIfPresent(long pos) {
        throw new AssertionError();
    }

    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
        at = @At("HEAD"), cancellable = true)
    private void multiforge$getChunk(int x, int z, ChunkStatus status, boolean load,
                                     CallbackInfoReturnable<ChunkAccess> cir) {
        if (!ZoneGuard.inZone()) {
            return;
        }
        ChunkHolder holder = getVisibleChunkIfPresent(ChunkPos.asLong(x, z));
        ChunkAccess chunk = holder == null ? null
            : holder.getFutureIfPresentUnchecked(status).getNow(ChunkHolder.UNLOADED_CHUNK).left().orElse(null);
        if (chunk != null || !load) {
            cir.setReturnValue(chunk);
            return;
        }
        ServerChunkCache cache = (ServerChunkCache) (Object) this;
        cir.setReturnValue(ZoneGuard.get().runOnMain(() -> cache.getChunk(x, z, status, true)));
    }

    @Inject(method = "getChunkNow", at = @At("HEAD"), cancellable = true)
    private void multiforge$getChunkNow(int x, int z, CallbackInfoReturnable<LevelChunk> cir) {
        if (!ZoneGuard.inZone()) {
            return;
        }
        ChunkHolder holder = getVisibleChunkIfPresent(ChunkPos.asLong(x, z));
        cir.setReturnValue(holder == null ? null : holder.getFullChunkFuture()
            .getNow(ChunkHolder.UNLOADED_LEVEL_CHUNK).left().orElse(null));
    }
}
