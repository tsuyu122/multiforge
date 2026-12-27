package net.multiforge.neoforge.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.multiforge.core.scheduler.ZoneGuard;
import net.multiforge.neoforge.zone.ZoneRandom;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Per-worker randomness, and block entities readable off the server thread. */
@Mixin(Level.class)
public abstract class ZoneLevelMixin {

    @Shadow
    @Final
    @Mutable
    public RandomSource random;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void multiforge$zoneRandom(CallbackInfo ci) {
        this.random = new ZoneRandom(this.random);
    }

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
