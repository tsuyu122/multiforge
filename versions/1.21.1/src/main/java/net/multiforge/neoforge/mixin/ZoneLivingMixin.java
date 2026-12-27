package net.multiforge.neoforge.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Death runs other mods' event handlers, which expect the server thread (they drop loot, spawn
 * entities, write data). A worker hands the whole death over and waits, with the others parked.
 */
@Mixin({LivingEntity.class, ServerPlayer.class})
public abstract class ZoneLivingMixin {

    @Inject(method = "die", at = @At("HEAD"), cancellable = true)
    private void multiforge$dieOnMain(DamageSource source, CallbackInfo ci) {
        if (ZoneGuard.inZone()) {
            LivingEntity self = (LivingEntity) (Object) this;
            ZoneGuard.get().runOnMain(() -> {
                self.die(source);
                return null;
            });
            ci.cancel();
        }
    }
}
