package net.multiforge.neoforge.mixin;

import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The point-of-interest index loads sections and recomputes village distances inside queries. */
@Mixin(PoiManager.class)
public abstract class ZonePoiMixin {

    @Inject(method = {
        "add",
        "remove"
    }, at = @At("HEAD"))
    private void multiforge$lock(CallbackInfo ci) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "add",
        "remove"
    }, at = @At("RETURN"))
    private void multiforge$unlock(CallbackInfo ci) {
        ZoneGuard.get().unlock();
    }

    @Inject(method = {
        "sectionsToVillage",
        "release"
    }, at = @At("HEAD"))
    private void multiforge$lockReturning(CallbackInfoReturnable<?> cir) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "sectionsToVillage",
        "release"
    }, at = @At("RETURN"))
    private void multiforge$unlockReturning(CallbackInfoReturnable<?> cir) {
        ZoneGuard.get().unlock();
    }
}
