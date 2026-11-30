package com.apocalypse.mod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Shared terrain and targeting utilities for all six gem abilities.
 *
 * Destruction is deliberately server-authoritative. The per-activation block
 * budget prevents a single ability from freezing a server on a large radius.
 */
public final class ApocalypseDestruction {
    public static final int MAX_BLOCKS_PER_ACTIVATION = 6_000;

    private ApocalypseDestruction() {}

    /**
     * Permanently destroys eligible blocks in a sphere. Returns the number
     * of blocks removed. Owner and allied players are never affected by the
     * entity damage helper in this class.
     */
    public static int destroySphere(ServerLevel level, Vec3 center, double radius,
                                    ServerPlayer source, boolean dropLoot) {
        if (radius <= 0 || radius > 48) {
            throw new IllegalArgumentException("Destruction radius must be between 0 and 48 blocks.");
        }

        int r = (int) Math.ceil(radius);
        BlockPos origin = BlockPos.containing(center);
        int removed = 0;
        double radiusSquared = radius * radius;

        for (BlockPos pos : BlockPos.betweenClosed(
                origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
            double dx = pos.getX() + 0.5 - center.x;
            double dy = pos.getY() + 0.5 - center.y;
            double dz = pos.getZ() + 0.5 - center.z;
            if (dx * dx + dy * dy + dz * dz > radiusSquared) continue;

            BlockState state = level.getBlockState(pos);
            if (!canDestroy(level, pos, state)) continue;

            if (level.destroyBlock(pos, dropLoot, source)) {
                removed++;
                if (removed >= MAX_BLOCKS_PER_ACTIVATION) break;
            }
        }

        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                center.x, center.y, center.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE,
                center.x, center.y, center.z, 70, radius * 0.35, radius * 0.2,
                radius * 0.35, 0.04);
        level.playSound(null, BlockPos.containing(center), SoundEvents.GENERIC_EXPLODE,
                SoundSource.PLAYERS, 4.0F, 0.65F + level.random.nextFloat() * 0.2F);
        return removed;
    }

    /** Damage nearby hostile living entities without harming the caster or allies. */
    public static int damageHostiles(ServerLevel level, Vec3 center, double radius,
                                     ServerPlayer source, float damage) {
        if (radius <= 0 || damage <= 0) return 0;
        AABB bounds = new AABB(center.x - radius, center.y - radius, center.z - radius,
                center.x + radius, center.y + radius, center.z + radius);
        int hit = 0;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, bounds,
                entity -> entity.isAlive() && entity.distanceToSqr(center) <= radius * radius)) {
            if (isProtected(source, target)) continue;
            if (target == source) continue;
            if (target.hurt(level.damageSources().playerAttack(source), damage)) hit++;
        }
        return hit;
    }

    /** Shared ally check: the caster and members of the caster's team are protected. */
    public static boolean isProtected(ServerPlayer source, LivingEntity target) {
        return target == source || source.isAlliedTo(target);
    }

    private static boolean canDestroy(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir() || state.getDestroySpeed(level, pos) < 0) return false;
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
