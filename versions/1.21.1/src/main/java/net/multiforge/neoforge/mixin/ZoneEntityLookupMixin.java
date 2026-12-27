package net.multiforge.neoforge.mixin;

import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lookups by id walk hash maps that entity changes rewrite. */
@Mixin(targets = "net.minecraft.world.level.entity.EntityLookup")
public abstract class ZoneEntityLookupMixin {

    @Inject(method = {
        "getEntity(I)Lnet/minecraft/world/level/entity/EntityAccess;",
        "getEntity(Ljava/util/UUID;)Lnet/minecraft/world/level/entity/EntityAccess;"
    }, at = @At("HEAD"))
    private void multiforge$lockReturning(CallbackInfoReturnable<?> cir) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "getEntity(I)Lnet/minecraft/world/level/entity/EntityAccess;",
        "getEntity(Ljava/util/UUID;)Lnet/minecraft/world/level/entity/EntityAccess;"
    }, at = @At("RETURN"))
    private void multiforge$unlockReturning(CallbackInfoReturnable<?> cir) {
        ZoneGuard.get().unlock();
    }
}
