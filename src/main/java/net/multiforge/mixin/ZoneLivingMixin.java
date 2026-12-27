package net.multiforge.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.util.DamageSource;
import net.multiforge.core.scheduler.ZoneGuard;
import net.multiforge.forge.ZoneHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Death runs other mods' event handlers, which expect the server thread (they drop loot, spawn
 * entities, write data). A worker hands the whole death over and waits, with the others parked.
 */
@Mixin(value = {LivingEntity.class, ServerPlayerEntity.class}, remap = false)
public abstract class ZoneLivingMixin {

    @Inject(method = "func_70645_a(Lnet/minecraft/util/DamageSource;)V", at = @At("HEAD"),
        cancellable = true, remap = false)
    private void multiforge$dieOnMain(DamageSource source, CallbackInfo ci) {
        if (ZoneGuard.inZone()) {
            ZoneHooks.dieOnMain((LivingEntity) (Object) this, source);
            ci.cancel();
        }
    }
}
