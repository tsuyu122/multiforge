package net.multiforge.mixin;

import net.minecraft.village.PointOfInterestManager;
import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The point-of-interest index loads sections and recomputes village distances inside queries. */
@Mixin(value = PointOfInterestManager.class, remap = false)
public abstract class ZonePoiMixin {

    @Inject(method = {
        "func_219135_a",
        "func_219140_a"
    }, at = @At("HEAD"), remap = false)
    private void multiforge$lock(CallbackInfo ci) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "func_219135_a",
        "func_219140_a"
    }, at = @At("RETURN"), remap = false)
    private void multiforge$unlock(CallbackInfo ci) {
        ZoneGuard.get().unlock();
    }

    @Inject(method = {
        "func_219150_a",
        "func_219142_b"
    }, at = @At("HEAD"), remap = false)
    private void multiforge$lockReturning(CallbackInfoReturnable<?> cir) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "func_219150_a",
        "func_219142_b"
    }, at = @At("RETURN"), remap = false)
    private void multiforge$unlockReturning(CallbackInfoReturnable<?> cir) {
        ZoneGuard.get().unlock();
    }
}
