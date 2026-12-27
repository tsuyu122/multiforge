package net.multiforge.mixin;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.multiforge.core.scheduler.ZoneGuard;
import net.multiforge.forge.ZoneHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * World changes made by zone workers take the world lock. So do neighbour updates: redstone wire
 * keeps state in the block object, which every zone shares.
 */
@Mixin(value = World.class, remap = false)
public abstract class ZoneWorldMixin {

    @Inject(method = {
        "func_241211_a_(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;II)Z",
        "func_175700_a(Lnet/minecraft/tileentity/TileEntity;)Z"
    }, at = @At("HEAD"), remap = false)
    private void multiforge$lockReturning(CallbackInfoReturnable<Boolean> cir) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "func_241211_a_(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;II)Z",
        "func_175700_a(Lnet/minecraft/tileentity/TileEntity;)Z"
    }, at = @At("RETURN"), remap = false)
    private void multiforge$unlockReturning(CallbackInfoReturnable<Boolean> cir) {
        ZoneGuard.get().unlock();
    }

    @Inject(method = {
        "func_175690_a(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/tileentity/TileEntity;)V",
        "func_175713_t(Lnet/minecraft/util/math/BlockPos;)V",
        "func_195593_d(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/Block;)V",
        "func_190524_a(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/Block;Lnet/minecraft/util/math/BlockPos;)V",
        "func_175695_a(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/Block;Lnet/minecraft/util/Direction;)V"
    }, at = @At("HEAD"), remap = false)
    private void multiforge$lock(CallbackInfo ci) {
        ZoneGuard.get().lock();
    }

    @Inject(method = {
        "func_175690_a(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/tileentity/TileEntity;)V",
        "func_175713_t(Lnet/minecraft/util/math/BlockPos;)V",
        "func_195593_d(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/Block;)V",
        "func_190524_a(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/Block;Lnet/minecraft/util/math/BlockPos;)V",
        "func_175695_a(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/Block;Lnet/minecraft/util/Direction;)V"
    }, at = @At("RETURN"), remap = false)
    private void multiforge$unlock(CallbackInfo ci) {
        ZoneGuard.get().unlock();
    }

    @Inject(
        method = "func_175625_s(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/tileentity/TileEntity;",
        at = @At("HEAD"),
        cancellable = true,
        remap = false
    )
    private void multiforge$workerTileEntity(BlockPos pos, CallbackInfoReturnable<TileEntity> cir) {
        if (ZoneGuard.inZone()) {
            cir.setReturnValue(ZoneHooks.tileEntity((World) (Object) this, pos));
        }
    }
}
