package net.multiforge.mixin;

import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.IChunk;
import net.minecraft.world.server.ServerChunkProvider;
import net.multiforge.forge.MultiForgeHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ultra-thin Mixin entrypoint for ServerChunkProvider lock-free chunk fast path.
 */
@Mixin(value = ServerChunkProvider.class, priority = 500, remap = false)
public abstract class ServerChunkProviderMixin {

    @Inject(
        method = "func_212849_a_(IILnet/minecraft/world/chunk/ChunkStatus;Z)Lnet/minecraft/world/chunk/IChunk;",
        at = @At("HEAD"),
        cancellable = true,
        remap = false
    )
    private void multiforge$workerChunkFastPath(
        int chunkX,
        int chunkZ,
        ChunkStatus requiredStatus,
        boolean load,
        CallbackInfoReturnable<IChunk> cir
    ) {
        if (MultiForgeHooks.tryWorkerChunkFastPath((ServerChunkProvider) (Object) this, chunkX, chunkZ, requiredStatus, load)) {
            cir.setReturnValue(MultiForgeHooks.consumeFastPathResult());
        }
    }

    /** Vanilla answers "not loaded" to every other thread, which would blind mob pathfinding. */
    @Inject(method = "func_225313_a(II)Lnet/minecraft/world/chunk/Chunk;", at = @At("HEAD"), cancellable = true, remap = false)
    private void multiforge$workerChunkNow(int chunkX, int chunkZ, CallbackInfoReturnable<net.minecraft.world.chunk.Chunk> cir) {
        if (net.multiforge.core.scheduler.ZoneGuard.inZone()) {
            cir.setReturnValue(MultiForgeHooks.loadedChunk((ServerChunkProvider) (Object) this, chunkX, chunkZ));
        }
    }
}
