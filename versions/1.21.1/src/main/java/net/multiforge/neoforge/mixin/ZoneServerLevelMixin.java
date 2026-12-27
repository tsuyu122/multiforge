package net.multiforge.neoforge.mixin;

import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTickList;
import net.multiforge.neoforge.zone.EntityZones;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Hands the entity tick loop to the zone engine. */
@Mixin(ServerLevel.class)
public abstract class ZoneServerLevelMixin {

    @Redirect(method = "tick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/entity/EntityTickList;forEach(Ljava/util/function/Consumer;)V"))
    private void multiforge$tickEntities(EntityTickList list, Consumer<Entity> ticker) {
        EntityZones.tick((ServerLevel) (Object) this, list, ticker);
    }
}
