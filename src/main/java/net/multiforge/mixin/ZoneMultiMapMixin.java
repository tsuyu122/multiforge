package net.multiforge.mixin;

import net.minecraft.util.ClassInheritanceMultiMap;
import net.multiforge.forge.ZoneHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Thread-safe chunk entity lists. */
@Mixin(value = ClassInheritanceMultiMap.class, remap = false)
public abstract class ZoneMultiMapMixin {

    @Inject(method = "<init>", at = @At("RETURN"), remap = false)
    private void multiforge$concurrent(CallbackInfo ci) {
        ZoneHooks.makeConcurrent(this);
    }
}
