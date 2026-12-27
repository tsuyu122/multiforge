package net.multiforge.neoforge.mixin;

import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adding an entity changes structures every zone shares. */
@Mixin(targets = "net.minecraft.world.level.entity.PersistentEntitySectionManager")
public abstract class ZoneSectionManagerMixin {

    @Inject(method = {
        "addEntity(Lnet/minecraft/world/level/entity/EntityAccess;Z)Z"
    }, at = @At("HEAD"))
    private void multiforge$lockReturning(CallbackInfoReturnable<?> cir) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "addEntity(Lnet/minecraft/world/level/entity/EntityAccess;Z)Z"
    }, at = @At("RETURN"))
    private void multiforge$unlockReturning(CallbackInfoReturnable<?> cir) {
        ZoneGuard.get().unlock();
    }
}
