package net.multiforge.neoforge.mixin;

import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Entity creation, explosions, block and game events take the world lock. */
@Mixin(targets = "net.minecraft.server.level.ServerLevel")
public abstract class ZoneServerLevelLockMixin {

    @Inject(method = {
        "blockEvent",
        "gameEvent"
    }, at = @At("HEAD"))
    private void multiforge$lock(CallbackInfo ci) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "blockEvent",
        "gameEvent"
    }, at = @At("RETURN"))
    private void multiforge$unlock(CallbackInfo ci) {
        ZoneGuard.get().unlock();
    }

    @Inject(method = {
        "addFreshEntity",
        "addWithUUID",
        "explode",
        "getRandomSequence"
    }, at = @At("HEAD"))
    private void multiforge$lockReturning(CallbackInfoReturnable<?> cir) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "addFreshEntity",
        "addWithUUID",
        "explode",
        "getRandomSequence"
    }, at = @At("RETURN"))
    private void multiforge$unlockReturning(CallbackInfoReturnable<?> cir) {
        ZoneGuard.get().unlock();
    }
}
