package net.multiforge.neoforge.mixin;

import net.minecraft.world.level.chunk.storage.SectionStorage;
import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The point-of-interest index loads sections and recomputes village distances inside queries. */
@Mixin(SectionStorage.class)
public abstract class ZonePoiStorageMixin {

    @Inject(method = {
        "setDirty"
    }, at = @At("HEAD"))
    private void multiforge$lock(CallbackInfo ci) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "setDirty"
    }, at = @At("RETURN"))
    private void multiforge$unlock(CallbackInfo ci) {
        ZoneGuard.get().unlock();
    }

    @Inject(method = {
        "get",
        "getOrLoad",
        "getOrCreate"
    }, at = @At("HEAD"))
    private void multiforge$lockReturning(CallbackInfoReturnable<?> cir) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "get",
        "getOrLoad",
        "getOrCreate"
    }, at = @At("RETURN"))
    private void multiforge$unlockReturning(CallbackInfoReturnable<?> cir) {
        ZoneGuard.get().unlock();
    }
}
