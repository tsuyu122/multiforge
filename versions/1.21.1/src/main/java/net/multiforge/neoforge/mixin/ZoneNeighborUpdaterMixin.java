package net.multiforge.neoforge.mixin;

import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The neighbour update stack is not thread safe. */
@Mixin(targets = "net.minecraft.world.level.redstone.CollectingNeighborUpdater")
public abstract class ZoneNeighborUpdaterMixin {

    @Inject(method = {
        "addAndRun"
    }, at = @At("HEAD"))
    private void multiforge$lock(CallbackInfo ci) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "addAndRun"
    }, at = @At("RETURN"))
    private void multiforge$unlock(CallbackInfo ci) {
        ZoneGuard.get().unlock();
    }
}
