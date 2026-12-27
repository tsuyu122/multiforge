package net.multiforge.mixin;

import net.minecraft.entity.LivingEntity;
import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Death credits scoreboards, advancements and loot shared by every zone. */
@Mixin(value = LivingEntity.class, remap = false)
public abstract class ZoneLivingMixin {

    @Inject(method = "func_70645_a(Lnet/minecraft/util/DamageSource;)V", at = @At("HEAD"), remap = false)
    private void multiforge$lock(CallbackInfo ci) {
        ZoneGuard.get().lock();
    }

    @Inject(method = "func_70645_a(Lnet/minecraft/util/DamageSource;)V", at = @At("RETURN"), remap = false)
    private void multiforge$unlock(CallbackInfo ci) {
        ZoneGuard.get().unlock();
    }
}
