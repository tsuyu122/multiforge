package net.multiforge.forge.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.multiforge.core.scheduler.ZoneGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Block entities readable off the server thread. */
@Mixin(Level.class)
public abstract class ZoneLevelMixin {

    /** Vanilla answers null to any thread but the server's. */
    @Inject(method = "getBlockEntity", at = @At("HEAD"), cancellable = true)
    private void multiforge$blockEntity(BlockPos pos, CallbackInfoReturnable<BlockEntity> cir) {
        if (!ZoneGuard.inZone()) {
            return;
        }
        Level level = (Level) (Object) this;
        if (level.isOutsideBuildHeight(pos)) {
            cir.setReturnValue(null);
            return;
        }
        ZoneGuard.get().lock();
        try {
            cir.setReturnValue(level.getChunkAt(pos).getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE));
        } finally {
            ZoneGuard.get().unlock();
        }
    }
}
