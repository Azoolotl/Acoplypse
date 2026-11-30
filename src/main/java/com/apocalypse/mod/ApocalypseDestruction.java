package com.apocalypse.mod;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Shared damage, ally-protection, and block-safety rules for all gem abilities.
 * Terrain mutations are performed by ApocalypseDestructionQueue so large
 * operations stay within the server's per-tick work budget.
 */
public final class ApocalypseDestruction {
    public static final int MAX_BLOCKS_PER_ACTIVATION = 150_000;

    private ApocalypseDestruction() {}

    /** Damage living entities in a sphere, excluding the caster and their allies. */
    public static int damageUnprotectedEntities(ServerLevel level, Vec3 center, double radius,
                                                ServerPlayer source, float damage) {
        if (level == null || center == null || source == null || radius <= 0 || damage <= 0) return 0;
        AABB bounds = new AABB(center.x - radius, center.y - radius, center.z - radius,
                center.x + radius, center.y + radius, center.z + radius);
        int hit = 0;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, bounds,
                entity -> entity.isAlive() && entity.distanceToSqr(center) <= radius * radius)) {
            if (isProtected(source, target)) continue;
            if (target.hurtServer(level, level.damageSources().playerAttack(source), damage)) hit++;
        }
        return hit;
    }

    /** Shared ally check: the caster and entities on the caster's scoreboard team are protected. */
    public static boolean isProtected(ServerPlayer source, LivingEntity target) {
        return source == null || target == source || source.isAlliedTo(target);
    }

    /** Central block blacklist used by every queued terrain effect. */
    public static boolean canDestroy(ServerLevel level, BlockPos pos, BlockState state) {
        if (!level.isInWorldBounds(pos) || state.isAir() || state.getDestroySpeed(level, pos) < 0) return false;
        if (level.getBlockEntity(pos) != null) return false;

        return !state.is(Blocks.BEDROCK)
                && !state.is(Blocks.BARRIER)
                && !state.is(Blocks.COMMAND_BLOCK)
                && !state.is(Blocks.CHAIN_COMMAND_BLOCK)
                && !state.is(Blocks.REPEATING_COMMAND_BLOCK)
                && !state.is(Blocks.STRUCTURE_BLOCK)
                && !state.is(Blocks.STRUCTURE_VOID)
                && !state.is(Blocks.JIGSAW)
                && !state.is(Blocks.END_PORTAL)
                && !state.is(Blocks.END_PORTAL_FRAME)
                && !state.is(Blocks.END_GATEWAY)
                && !state.is(Blocks.REINFORCED_DEEPSLATE);
    }
}
