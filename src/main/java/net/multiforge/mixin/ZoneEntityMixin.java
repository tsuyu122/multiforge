package net.multiforge.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.world.server.ServerWorld;
import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Changing dimension touches two worlds, so the server thread does it. */
@Mixin(value = Entity.class, remap = false)
public abstract class ZoneEntityMixin {

    @Inject(
        method = "func_241206_a_(Lnet/minecraft/world/server/ServerWorld;)Lnet/minecraft/entity/Entity;",
        at = @At("HEAD"),
        cancellable = true,
        remap = false
    )
    private void multiforge$changeDimensionOnMain(ServerWorld target, CallbackInfoReturnable<Entity> cir) {
        if (ZoneGuard.inZone()) {
            cir.setReturnValue(net.multiforge.forge.ZoneHooks.changeDimensionOnMain((Entity) (Object) this, target));
        }
    }
}
