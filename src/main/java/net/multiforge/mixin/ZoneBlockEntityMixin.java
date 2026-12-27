package net.multiforge.mixin;

import net.minecraft.tileentity.ITickableTileEntity;
import net.minecraft.world.World;
import net.multiforge.forge.MultiForgeHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Postpones vanilla block entity ticks and runs them zone by zone after the loop. */
@Mixin(value = World.class, remap = false)
public abstract class ZoneBlockEntityMixin {

    @Redirect(
        method = "func_217391_K()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/tileentity/ITickableTileEntity;func_73660_a()V", remap = false),
        remap = false
    )
    private void multiforge$bufferBlockEntity(ITickableTileEntity ticking) {
        MultiForgeHooks.tickBlockEntity((World) (Object) this, ticking);
    }

    @Inject(
        method = "func_217391_K()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/profiler/IProfiler;func_219895_b(Ljava/lang/String;)V", remap = false),
        remap = false
    )
    private void multiforge$flushBlockEntities(CallbackInfo ci) {
        MultiForgeHooks.flushBlockEntities((World) (Object) this);
    }
}
