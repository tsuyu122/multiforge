package net.multiforge.forge;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.SectionPos;
import net.minecraft.util.math.vector.Vector3d;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.server.ServerChunkProvider;

/**
 * Whether an entity is on or against another mod's block, counting where this tick will take it.
 * The game calls the block back (standing on it, falling on it, being inside it), and that code of
 * the mod expects the server thread: a Create depot takes in items dropped on it, for one.
 * Server thread only.
 */
public final class ModBlocks {

    private static final Map<Block, Boolean> MODDED = new IdentityHashMap<>();

    /** Chunk sections asked about this tick: does any block in there belong to a mod? */
    private static final Map<Long, Boolean> SECTIONS = new HashMap<>();
    private static World cachedLevel;
    private static long cachedTime;

    private ModBlocks() {
    }

    public static boolean touches(Entity entity) {
        World world = entity.field_70170_p;
        AxisAlignedBB box = entity.func_174813_aQ();
        Vector3d motion = entity.func_213322_ci();
        int minX = MathHelper.func_76128_c(box.field_72340_a + Math.min(motion.field_72450_a, 0) - 0.3);
        int maxX = MathHelper.func_76128_c(box.field_72336_d + Math.max(motion.field_72450_a, 0) + 0.3);
        // One block down: fences and the like reach above their own block.
        int minY = MathHelper.func_76128_c(box.field_72338_b + Math.min(motion.field_72448_b, 0) - 1.0);
        int maxY = MathHelper.func_76128_c(box.field_72337_e + Math.max(motion.field_72448_b, 0));
        int minZ = MathHelper.func_76128_c(box.field_72339_c + Math.min(motion.field_72449_c, 0) - 0.3);
        int maxZ = MathHelper.func_76128_c(box.field_72334_f + Math.max(motion.field_72449_c, 0) + 0.3);
        if (world != cachedLevel || world.func_82737_E() != cachedTime) {
            SECTIONS.clear();
            cachedLevel = world;
            cachedTime = world.func_82737_E();
        }
        boolean any = false;
        for (int x = minX >> 4; x <= maxX >> 4 && !any; x++) {
            for (int z = minZ >> 4; z <= maxZ >> 4 && !any; z++) {
                for (int y = Math.max(minY >> 4, 0); y <= Math.min(maxY >> 4, 15) && !any; y++) {
                    any = sectionHasModBlock(world, x, y, z);
                }
            }
        }
        if (!any) {
            return false;
        }
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = minY; y <= maxY; y++) {
                    pos.func_181079_c(x, y, z);
                    Chunk chunk = loaded(world, x >> 4, z >> 4);
                    if (chunk != null && modded(chunk.func_180495_p(pos).func_177230_c())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean sectionHasModBlock(World world, int x, int y, int z) {
        long key = SectionPos.func_218166_b(x, y, z);
        Boolean known = SECTIONS.get(key);
        if (known == null) {
            Chunk chunk = loaded(world, x, z);
            ChunkSection section = chunk == null ? null : chunk.func_76587_i()[y];
            // The palette answers without looking at the 4096 blocks.
            known = section != null && section.func_235962_a_(state -> modded(state.func_177230_c()));
            SECTIONS.put(key, known);
        }
        return known;
    }

    /** Never loads or waits for a chunk: asking must not cost the server thread a chunk load. */
    private static Chunk loaded(World world, int x, int z) {
        return ((ServerChunkProvider) world.func_72863_F()).func_225313_a(x, z);
    }

    private static boolean modded(Block block) {
        Boolean known = MODDED.get(block);
        if (known == null) {
            ResourceLocation id = block.getRegistryName();
            known = id == null || !"minecraft".equals(id.func_110624_b());
            MODDED.put(block, known);
        }
        return known;
    }
}
