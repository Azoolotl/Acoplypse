package com.apocalypse.mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Server-side scheduler for Tempest's twelve-strike Divine Tempest.
 *
 * Lightning is simulated with server particles, sounds, damage and knockback
 * rather than vanilla LightningBolt entities. This keeps ally immunity reliable
 * and prevents incidental fire or block ignition.
 */
public final class TempestStormManager {
    private static final int STRIKE_COUNT = 12;
    private static final int STRIKE_INTERVAL_TICKS = 4;
    private static final int FIRST_STRIKE_DELAY_TICKS = 3;
    private static final int FINAL_WAVE_DELAY_TICKS = 8;
    private static final double STORM_RADIUS = 50.0;
    private static final double STRIKE_RADIUS = 5.5;
    private static final float STRIKE_DAMAGE = 24.0F;
    private static final double SHOCKWAVE_LENGTH = 48.0;
    private static final double SHOCKWAVE_WIDTH = 13.0;
    private static final float SHOCKWAVE_DAMAGE = 34.0F;
    private static final int MAX_ACTIVE_STORMS = 3;

    private static final List<Storm> STORMS = new ArrayList<>();

    private TempestStormManager() {}

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> tick());
    }

    /** Begin a player-centered storm; each available enemy is assigned at most one bolt. */
    public static boolean launchStorm(ServerPlayer owner) {
        if (owner == null || !owner.isAlive() || owner.isRemoved()
                || STORMS.size() >= MAX_ACTIVE_STORMS) {
            return false;
        }

        ServerLevel level = owner.level();
        Vec3 stormCenter = owner.position();
        AABB searchBox = new AABB(
                stormCenter.x - STORM_RADIUS, stormCenter.y - STORM_RADIUS,
                stormCenter.z - STORM_RADIUS,
                stormCenter.x + STORM_RADIUS, stormCenter.y + STORM_RADIUS,
                stormCenter.z + STORM_RADIUS);

        List<LivingEntity> candidates = new ArrayList<>(level.getEntitiesOfClass(
                LivingEntity.class, searchBox,
                entity -> entity.isAlive()
                        && entity.distanceToSqr(stormCenter) <= STORM_RADIUS * STORM_RADIUS
                        && !ApocalypseDestruction.isProtected(owner, entity)));
        candidates.sort((a, b) -> Double.compare(
                a.distanceToSqr(stormCenter), b.distanceToSqr(stormCenter)));

        long startTick = level.getGameTime();
        List<Strike> strikes = new ArrayList<>(STRIKE_COUNT);
        for (int i = 0; i < STRIKE_COUNT; i++) {
            LivingEntity target = i < candidates.size() ? candidates.get(i) : null;
            strikes.add(new Strike(
                    startTick + FIRST_STRIKE_DELAY_TICKS + (long) i * STRIKE_INTERVAL_TICKS,
                    target,
                    createFallbackPoint(owner, level)));
        }

        STORMS.add(new Storm(level, owner, strikes, startTick));
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                owner.getX(), owner.getY() + 1.0, owner.getZ(),
                110, 2.2, 1.2, 2.2, 0.18);
        level.sendParticles(ParticleTypes.END_ROD,
                owner.getX(), owner.getY() + 1.0, owner.getZ(),
                55, 1.8, 1.0, 1.8, 0.08);
        level.playSound(null, owner.blockPosition(), SoundEvents.END_PORTAL_SPAWN,
                SoundSource.PLAYERS, 2.0F, 1.25F);
        owner.displayClientMessage(Component.literal(
                "TEMPEST // DIVINE TEMPEST — twelve strikes incoming."), true);
        return true;
    }

    public static int activeStorms() {
        return STORMS.size();
    }

    private static Vec3 createFallbackPoint(ServerPlayer owner, ServerLevel level) {
        double angle = level.random.nextDouble() * Math.PI * 2.0;
        double radius = 12.0 + level.random.nextDouble() * 34.0;
        double yOffset = (level.random.nextDouble() - 0.5) * 10.0;
        return owner.position().add(
                Math.cos(angle) * radius, yOffset, Math.sin(angle) * radius);
    }

    private static void tick() {
        Iterator<Storm> iterator = STORMS.iterator();
        while (iterator.hasNext()) {
            Storm storm = iterator.next();
            if (!storm.owner.isAlive() || storm.owner.isRemoved()
                    || storm.owner.level() != storm.level) {
                iterator.remove();
                continue;
            }

            long now = storm.level.getGameTime();
            while (storm.nextStrike < STRIKE_COUNT
                    && now >= storm.strikes.get(storm.nextStrike).strikeAt) {
                performStrike(storm, storm.strikes.get(storm.nextStrike));
                storm.nextStrike++;
            }

            long finalWaveAt = storm.startTick + FIRST_STRIKE_DELAY_TICKS
                    + (long) (STRIKE_COUNT - 1) * STRIKE_INTERVAL_TICKS
                    + FINAL_WAVE_DELAY_TICKS;
            if (storm.nextStrike >= STRIKE_COUNT && now >= finalWaveAt) {
                performFinalShockwave(storm);
                iterator.remove();
            }
        }
    }

    private static void performStrike(Storm storm, Strike strike) {
        ServerLevel level = storm.level;
        ServerPlayer owner = storm.owner;
        Vec3 impact = resolveTargetPosition(storm, strike);

        AABB bounds = new AABB(
                impact.x - STRIKE_RADIUS, impact.y - STRIKE_RADIUS, impact.z - STRIKE_RADIUS,
                impact.x + STRIKE_RADIUS, impact.y + STRIKE_RADIUS, impact.z + STRIKE_RADIUS);
        int hit = 0;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, bounds,
                entity -> entity.isAlive()
                        && entity.distanceToSqr(impact) <= STRIKE_RADIUS * STRIKE_RADIUS)) {
            if (ApocalypseDestruction.isProtected(owner, target)) continue;

            if (target.hurtServer(level, level.damageSources().playerAttack(owner), STRIKE_DAMAGE)) {
                hit++;
            }
            Vec3 away = target.position().subtract(impact);
            if (away.lengthSqr() < 1.0E-5) away = new Vec3(0.0, 0.0, 1.0);
            target.addDeltaMovement(away.normalize().scale(0.85).add(0.0, 0.45, 0.0));
        }

        // A bright vertical column makes each strike readable without spawning
        // vanilla lightning entities that could bypass the mod's ally safeguards.
        for (int step = 0; step < 9; step++) {
            double y = impact.y + 2.0 + step * 2.0;
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    impact.x, y, impact.z, 10, 0.55, 0.45, 0.55, 0.12);
        }
        level.sendParticles(ParticleTypes.EXPLOSION,
                impact.x, impact.y + 1.0, impact.z, 8, 0.45, 0.65, 0.45, 0.02);
        level.sendParticles(ParticleTypes.END_ROD,
                impact.x, impact.y + 1.0, impact.z, 35, 1.7, 1.4, 1.7, 0.16);
        level.playSound(null, BlockPos.containing(impact), SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.PLAYERS, 1.3F, 1.75F);

        storm.successfulHits += hit;
        storm.strikesLanded++;
    }

    private static Vec3 resolveTargetPosition(Storm storm, Strike strike) {
        LivingEntity target = strike.target;
        if (target == null || !target.isAlive() || target.isRemoved()
                || target.level() != storm.level
                || ApocalypseDestruction.isProtected(storm.owner, target)
                || target.distanceToSqr(storm.owner.position()) > STORM_RADIUS * STORM_RADIUS) {
            strike.target = null;
            return strike.fallback;
        }
        return target.position().add(0.0, Math.max(0.5, target.getBbHeight() * 0.5), 0.0);
    }

    private static void performFinalShockwave(Storm storm) {
        ServerLevel level = storm.level;
        ServerPlayer owner = storm.owner;
        Vec3 look = owner.getLookAngle();
        Vec3 direction = new Vec3(look.x, 0.0, look.z);
        if (direction.lengthSqr() < 1.0E-5) direction = new Vec3(0.0, 0.0, 1.0);
        direction = direction.normalize();

        Vec3 start = owner.position().add(direction.scale(1.5)).add(0.0, 0.5, 0.0);
        boolean terrainQueued = ApocalypseDestructionQueue.queueShockwave(
                level, start, direction, SHOCKWAVE_LENGTH, SHOCKWAVE_WIDTH, owner, false);

        Vec3 end = start.add(direction.scale(SHOCKWAVE_LENGTH));
        double halfWidth = SHOCKWAVE_WIDTH * 0.5;
        AABB bounds = new AABB(
                Math.min(start.x, end.x) - halfWidth - 1.0,
                Math.min(start.y, end.y) - 8.0,
                Math.min(start.z, end.z) - halfWidth - 1.0,
                Math.max(start.x, end.x) + halfWidth + 1.0,
                Math.max(start.y, end.y) + 8.0,
                Math.max(start.z, end.z) + halfWidth + 1.0);

        int waveHits = 0;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, bounds,
                entity -> entity.isAlive())) {
            if (ApocalypseDestruction.isProtected(owner, target)) continue;

            Vec3 relative = target.position().subtract(start);
            double along = relative.dot(direction);
            if (along < 0.0 || along > SHOCKWAVE_LENGTH) continue;
            Vec3 perpendicular = relative.subtract(direction.scale(along));
            if (perpendicular.lengthSqr() > (halfWidth + 1.0) * (halfWidth + 1.0)) continue;

            if (target.hurtServer(level, level.damageSources().playerAttack(owner), SHOCKWAVE_DAMAGE)) {
                waveHits++;
            }
            target.addDeltaMovement(direction.scale(1.9).add(0.0, 0.65, 0.0));
        }

        for (int step = 0; step <= 16; step++) {
            Vec3 point = start.add(direction.scale(SHOCKWAVE_LENGTH * step / 16.0));
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    point.x, point.y + 0.6, point.z, 24,
                    1.2, 0.9, 1.2, 0.16);
            level.sendParticles(ParticleTypes.END_ROD,
                    point.x, point.y + 0.4, point.z, 8,
                    0.8, 0.35, 0.8, 0.08);
        }
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                end.x, end.y, end.z, 1, 0.0, 0.0, 0.0, 0.0);
        level.playSound(null, BlockPos.containing(start), SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.PLAYERS, 4.0F, 1.1F);

        if (!terrainQueued) {
            owner.displayClientMessage(Component.literal(
                    "Tempest shockwave fired, but the terrain queue is full; its terrain impact was skipped."), true);
        }
        owner.displayClientMessage(Component.literal(
                "DIVINE TEMPEST // " + storm.strikesLanded + " lightning strikes; "
                        + storm.successfulHits + " strike hits; " + waveHits + " shockwave hits."), true);
    }

    private static final class Storm {
        private final ServerLevel level;
        private final ServerPlayer owner;
        private final List<Strike> strikes;
        private final long startTick;
        private int nextStrike;
        private int strikesLanded;
        private int successfulHits;

        private Storm(ServerLevel level, ServerPlayer owner, List<Strike> strikes, long startTick) {
            this.level = level;
            this.owner = owner;
            this.strikes = strikes;
            this.startTick = startTick;
        }
    }

    private static final class Strike {
        private final long strikeAt;
        private LivingEntity target;
        private final Vec3 fallback;

        private Strike(long strikeAt, LivingEntity target, Vec3 fallback) {
            this.strikeAt = strikeAt;
            this.target = target;
            this.fallback = fallback;
        }
    }
}
