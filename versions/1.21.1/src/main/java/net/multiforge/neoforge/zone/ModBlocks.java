package net.multiforge.neoforge.zone;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Whether an entity is on or against another mod's block, counting where this tick will take it.
 * The game calls the block back (standing on it, falling on it, being inside it), and that code of
 * the mod expects the server thread: a Create depot takes in items dropped on it, for one.
 * Server thread only.
 */
final class ModBlocks {

    private static final Map<Block, Boolean> MODDED = new IdentityHashMap<>();

    /** Chunk sections asked about this tick: does any block in there belong to a mod? */
    private static final Map<Long, Boolean> SECTIONS = new HashMap<>();
    private static ServerLevel cachedLevel;
    private static long cachedTime;

    private ModBlocks() {
    }

    static boolean touches(ServerLevel level, Entity entity) {
        AABB box = entity.getBoundingBox();
        Vec3 motion = entity.getDeltaMovement();
        int minX = Mth.floor(box.minX + Math.min(motion.x, 0) - 0.3);
        int maxX = Mth.floor(box.maxX + Math.max(motion.x, 0) + 0.3);
        // One block down: fences and the like reach above their own block.
        int minY = Mth.floor(box.minY + Math.min(motion.y, 0) - 1.0);
        int maxY = Mth.floor(box.maxY + Math.max(motion.y, 0));
        int minZ = Mth.floor(box.minZ + Math.min(motion.z, 0) - 0.3);
        int maxZ = Mth.floor(box.maxZ + Math.max(motion.z, 0) + 0.3);
        if (level != cachedLevel || level.getGameTime() != cachedTime) {
            SECTIONS.clear();
            cachedLevel = level;
            cachedTime = level.getGameTime();
        }
        boolean any = false;
        for (int x = minX >> 4; x <= maxX >> 4 && !any; x++) {
            for (int z = minZ >> 4; z <= maxZ >> 4 && !any; z++) {
                for (int y = minY >> 4; y <= maxY >> 4 && !any; y++) {
                    any = sectionHasModBlock(level, x, y, z);
                }
            }
        }
        if (!any) {
            return false;
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = minY; y <= maxY; y++) {
                    pos.set(x, y, z);
                    // getChunkNow never loads or waits for a chunk.
                    LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                    if (chunk != null && modded(chunk.getBlockState(pos).getBlock())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean sectionHasModBlock(ServerLevel level, int x, int y, int z) {
        long key = SectionPos.asLong(x, y, z);
        Boolean known = SECTIONS.get(key);
        if (known == null) {
            known = false;
            LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
            if (chunk != null) {
                int index = chunk.getSectionIndexFromSectionY(y);
                // The palette answers without looking at the 4096 blocks.
                known = index >= 0 && index < chunk.getSections().length
                    && chunk.getSections()[index].maybeHas(state -> modded(state.getBlock()));
            }
            SECTIONS.put(key, known);
        }
        return known;
    }

    private static boolean modded(Block block) {
        Boolean known = MODDED.get(block);
        if (known == null) {
            known = !"minecraft".equals(BuiltInRegistries.BLOCK.getKey(block).getNamespace());
            MODDED.put(block, known);
        }
        return known;
    }
}
