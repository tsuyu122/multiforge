package net.multiforge.mixin;

import net.minecraft.world.server.ServerWorld;
import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Entity add/remove, block events and explosions by zone workers take the world lock. */
@Mixin(value = ServerWorld.class, remap = false)
public abstract class ZoneServerWorldMixin {

    @Inject(method = {
        "func_72838_d(Lnet/minecraft/entity/Entity;)Z",
        "func_230546_a_(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/DamageSource;Lnet/minecraft/world/ExplosionContext;DDDFZLnet/minecraft/world/Explosion$Mode;)Lnet/minecraft/world/Explosion;"
    }, at = @At("HEAD"), remap = false)
    private void multiforge$lockReturning(CallbackInfoReturnable<Object> cir) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "func_72838_d(Lnet/minecraft/entity/Entity;)Z",
        "func_230546_a_(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/DamageSource;Lnet/minecraft/world/ExplosionContext;DDDFZLnet/minecraft/world/Explosion$Mode;)Lnet/minecraft/world/Explosion;"
    }, at = @At("RETURN"), remap = false)
    private void multiforge$unlockReturning(CallbackInfoReturnable<Object> cir) {
        ZoneGuard.get().unlock();
    }

    @Inject(method = {
        "func_175641_c(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/Block;II)V",
        "func_217467_h(Lnet/minecraft/entity/Entity;)V"
    }, at = @At("HEAD"), remap = false)
    private void multiforge$lock(CallbackInfo ci) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "func_175641_c(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/Block;II)V",
        "func_217467_h(Lnet/minecraft/entity/Entity;)V"
    }, at = @At("RETURN"), remap = false)
    private void multiforge$unlock(CallbackInfo ci) {
        ZoneGuard.get().unlock();
    }
}
