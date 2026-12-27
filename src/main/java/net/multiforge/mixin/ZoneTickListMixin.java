package net.multiforge.mixin;

import net.minecraft.world.server.ServerTickList;
import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The scheduled tick list is a plain TreeSet: every worker access takes the world lock. */
@Mixin(value = ServerTickList.class, remap = false)
public abstract class ZoneTickListMixin {

    @Inject(method = "func_205362_a(Lnet/minecraft/util/math/BlockPos;Ljava/lang/Object;ILnet/minecraft/world/TickPriority;)V",
        at = @At("HEAD"), remap = false)
    private void multiforge$lock(CallbackInfo ci) {
        ZoneGuard.get().lock();
    }

    @Inject(method = "func_205362_a(Lnet/minecraft/util/math/BlockPos;Ljava/lang/Object;ILnet/minecraft/world/TickPriority;)V",
        at = @At("RETURN"), remap = false)
    private void multiforge$unlock(CallbackInfo ci) {
        ZoneGuard.get().unlock();
    }

    @Inject(method = {
        "func_205359_a(Lnet/minecraft/util/math/BlockPos;Ljava/lang/Object;)Z",
        "func_205361_b(Lnet/minecraft/util/math/BlockPos;Ljava/lang/Object;)Z"
    }, at = @At("HEAD"), remap = false)
    private void multiforge$lockReturning(CallbackInfoReturnable<Boolean> cir) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "func_205359_a(Lnet/minecraft/util/math/BlockPos;Ljava/lang/Object;)Z",
        "func_205361_b(Lnet/minecraft/util/math/BlockPos;Ljava/lang/Object;)Z"
    }, at = @At("RETURN"), remap = false)
    private void multiforge$unlockReturning(CallbackInfoReturnable<Boolean> cir) {
        ZoneGuard.get().unlock();
    }
}
