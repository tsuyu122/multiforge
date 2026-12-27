package net.multiforge.mixin;

import net.minecraft.world.chunk.storage.RegionSectionCache;
import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The point-of-interest index loads sections and recomputes village distances inside queries. */
@Mixin(value = RegionSectionCache.class, remap = false)
public abstract class ZonePoiStorageMixin {

    @Inject(method = {
        "func_219116_a"
    }, at = @At("HEAD"), remap = false)
    private void multiforge$lock(CallbackInfo ci) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "func_219116_a"
    }, at = @At("RETURN"), remap = false)
    private void multiforge$unlock(CallbackInfo ci) {
        ZoneGuard.get().unlock();
    }

    @Inject(method = {
        "func_219106_c",
        "func_219113_d",
        "func_235995_e_"
    }, at = @At("HEAD"), remap = false)
    private void multiforge$lockReturning(CallbackInfoReturnable<?> cir) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "func_219106_c",
        "func_219113_d",
        "func_235995_e_"
    }, at = @At("RETURN"), remap = false)
    private void multiforge$unlockReturning(CallbackInfoReturnable<?> cir) {
        ZoneGuard.get().unlock();
    }
}
