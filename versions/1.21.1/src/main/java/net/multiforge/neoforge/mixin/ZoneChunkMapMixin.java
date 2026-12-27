package net.multiforge.neoforge.mixin;

import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The tracked entity map is read by broadcasts and written by entity changes. */
@Mixin(targets = "net.minecraft.server.level.ChunkMap")
public abstract class ZoneChunkMapMixin {

    @Inject(method = {
        "addEntity",
        "removeEntity",
        "broadcast",
        "broadcastAndSend"
    }, at = @At("HEAD"))
    private void multiforge$lock(CallbackInfo ci) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "addEntity",
        "removeEntity",
        "broadcast",
        "broadcastAndSend"
    }, at = @At("RETURN"))
    private void multiforge$unlock(CallbackInfo ci) {
        ZoneGuard.get().unlock();
    }
}
