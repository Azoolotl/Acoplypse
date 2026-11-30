package com.apocalypse.mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Server-side scheduler for Pyroclasm's eight-meteor volley.
 *
 * Meteors are lightweight scheduled effects rather than independent entities:
 * this avoids entity spam while still allowing targets to move during flight.
 */
public final class PyroclasmVolleyManager {
    private static final int METEOR_COUNT = 8;
    private static final int MAX_ACTIVE_VOLLEYS = 4;
    private static final int LAUNCH_INTERVAL_TICKS = 3;
    private static final int FLIGHT_TICKS = 20;
    private static final double TARGET_SEARCH_RADIUS = 42.0;
    private static final double IMPACT_RADIUS = 15.0;
    private static final float IMPACT_DAMAGE = 45.0F;

    private static final List<Volley> VOLLEYS = new ArrayList<>();

    private PyroclasmVolleyManager() {}

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> tick());
    }

    /**
     * Begins a volley aimed at the supplied point. Up to eight distinct,
     * unprotected living targets near that point are assigned to meteors.
     */
    public static boolean launchVolley(ServerPlayer owner, Vec3 aimPoint) {
        if (owner == null || aimPoint == null || !aimPoint.isFinite()
                || VOLLEYS.size() >= MAX_ACTIVE_VOLLEYS) {
            return false;
        }

        ServerLevel level = owner.level();
        AABB searchBox = new AABB(
                aimPoint.x - TARGET_SEARCH_RADIUS, aimPoint.y - TARGET_SEARCH_RADIUS,
                aimPoint.z - TARGET_SEARCH_RADIUS,
                aimPoint.x + TARGET_SEARCH_RADIUS, aimPoint.y + TARGET_SEARCH_RADIUS,
                aimPoint.z + TARGET_SEARCH_RADIUS);

        List<LivingEntity> candidates = new ArrayList<>(level.getEntitiesOfClass(
                LivingEntity.class, searchBox,
                entity -> entity.isAlive()
                        && entity.distanceToSqr(aimPoint) <= TARGET_SEARCH_RADIUS * TARGET_SEARCH_RADIUS
                        && !ApocalypseDestruction.isProtected(owner, entity)));
        candidates.sort((a, b) -> Double.compare(
                a.distanceToSqr(aimPoint), b.distanceToSqr(aimPoint)));

        long startTick = level.getGameTime();
        List<Meteor> meteors = new ArrayList<>(METEOR_COUNT);
        for (int i = 0; i < METEOR_COUNT; i++) {
            LivingEntity target = i < candidates.size() ? candidates.get(i) : null;
            double angle = (Math.PI * 2.0 * i) / METEOR_COUNT;
            double spread = (i % 2 == 0) ? 4.0 : 9.0;
            Vec3 fallback = aimPoint.add(Math.cos(angle) * spread, 0.0,
                    Math.sin(angle) * spread);
            meteors.add(new Meteor(startTick + (long) i * LAUNCH_INTERVAL_TICKS,
                    target, fallback));
        }

        VOLLEYS.add(new Volley(level, owner, meteors));
        owner.displayClientMessage(net.minecraft.network.chat.Component.literal(
                "PYROCLASM // APOCALYPTIC ERUPTION — eight meteors locked."), true);
        level.playSound(null, owner.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.PLAYERS, 1.4F, 0.7F);
        level.sendParticles(ParticleTypes.FLAME,
                owner.getX(), owner.getY() + 1.0, owner.getZ(),
                65, 0.9, 0.8, 0.9, 0.12);
        level.sendParticles(ParticleTypes.LAVA,
                owner.getX(), owner.getY() + 1.0, owner.getZ(),
                18, 0.65, 0.55, 0.65, 0.04);
        return true;
    }

    public static int activeVolleys() {
        return VOLLEYS.size();
    }

    private static void tick() {
        Iterator<Volley> volleyIterator = VOLLEYS.iterator();
        while (volleyIterator.hasNext()) {
            Volley volley = volleyIterator.next();
            if (!volley.owner.isAlive() || volley.owner.isRemoved()
                    || volley.owner.level() != volley.level) {
                volleyIterator.remove();
                continue;
            }

            boolean finished = true;
            long now = volley.level.getGameTime();
            for (Meteor meteor : volley.meteors) {
                if (meteor.finished) continue;
                finished = false;
                tickMeteor(volley, meteor, now);
            }
            if (finished || volley.meteors.stream().allMatch(meteor -> meteor.finished)) {
                volleyIterator.remove();
            }
        }
    }

    private static void tickMeteor(Volley volley, Meteor meteor, long now) {
        if (now < meteor.launchAt) return;

        if (!meteor.launched) {
            meteor.launched = true;
            Vec3 initialDestination = destination(volley, meteor);
            meteor.origin = initialDestination.add(0.0, 32.0, 0.0);
            volley.level.playSound(null, BlockPos.containing(initialDestination),
                    SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.65F, 1.5F);
        }

        Vec3 destination = destination(volley, meteor);
        double progress = Math.min(1.0, (meteor.age + 1.0) / FLIGHT_TICKS);
        Vec3 position = meteor.origin.lerp(destination, progress);

        volley.level.sendParticles(ParticleTypes.FLAME,
                position.x, position.y, position.z, 15,
                0.45, 0.45, 0.45, 0.08);
        volley.level.sendParticles(ParticleTypes.LAVA,
                position.x, position.y, position.z, 3,
                0.22, 0.22, 0.22, 0.02);
        volley.level.sendParticles(ParticleTypes.LARGE_SMOKE,
                position.x, position.y, position.z, 5,
                0.35, 0.35, 0.35, 0.015);

        meteor.age++;
        if (meteor.age >= FLIGHT_TICKS) {
            impact(volley, destination);
            meteor.finished = true;
        }
    }

    private static Vec3 destination(Volley volley, Meteor meteor) {
        LivingEntity target = meteor.target;
        if (target != null && (!target.isAlive() || target.isRemoved()
                || target.level() != volley.level
                || ApocalypseDestruction.isProtected(volley.owner, target))) {
            meteor.target = null;
            target = null;
        }
        return target == null ? meteor.fallback : target.position();
    }

    private static void impact(Volley volley, Vec3 center) {
        ServerLevel level = volley.level;
        ServerPlayer owner = volley.owner;

        // Terrain removal is queued, bounded, permanent, and suppresses block drops.
        boolean terrainQueued = ApocalypseDestructionQueue.queueSphere(
                level, center, IMPACT_RADIUS, owner, false);

        int hit = ApocalypseDestruction.damageUnprotectedEntities(
                level, center, IMPACT_RADIUS, owner, IMPACT_DAMAGE);

        AABB bounds = new AABB(
                center.x - IMPACT_RADIUS, center.y - IMPACT_RADIUS, center.z - IMPACT_RADIUS,
                center.x + IMPACT_RADIUS, center.y + IMPACT_RADIUS, center.z + IMPACT_RADIUS);
        int ignited = 0;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, bounds,
                entity -> entity.isAlive()
                        && entity.distanceToSqr(center) <= IMPACT_RADIUS * IMPACT_RADIUS)) {
            if (ApocalypseDestruction.isProtected(owner, target)) continue;

            target.igniteForSeconds(8.0F);
            Vec3 away = target.position().subtract(center);
            if (away.lengthSqr() < 1.0E-5) away = new Vec3(0.0, 1.0, 0.0);
            target.addDeltaMovement(away.normalize().scale(1.6).add(0.0, 0.65, 0.0));
            ignited++;
        }

        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                center.x, center.y, center.z, 2, 1.2, 0.8, 1.2, 0.0);
        level.sendParticles(ParticleTypes.FLAME,
                center.x, center.y, center.z, 180,
                5.0, 3.0, 5.0, 0.22);
        level.sendParticles(ParticleTypes.LAVA,
                center.x, center.y, center.z, 65,
                4.0, 2.0, 4.0, 0.12);
        level.sendParticles(ParticleTypes.LARGE_SMOKE,
                center.x, center.y, center.z, 95,
                4.5, 3.0, 4.5, 0.045);
        level.playSound(null, BlockPos.containing(center), SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.PLAYERS, 5.0F, 0.55F + level.random.nextFloat() * 0.15F);

        if (!terrainQueued) {
            owner.displayClientMessage(net.minecraft.network.chat.Component.literal(
                    "Pyroclasm impact landed, but the terrain queue is full; this impact dealt no terrain damage."), true);
        }
    }

    private static final class Volley {
        private final ServerLevel level;
        private final ServerPlayer owner;
        private final List<Meteor> meteors;

        private Volley(ServerLevel level, ServerPlayer owner, List<Meteor> meteors) {
            this.level = level;
            this.owner = owner;
            this.meteors = meteors;
        }
    }

    private static final class Meteor {
        private final long launchAt;
        private LivingEntity target;
        private final Vec3 fallback;
        private Vec3 origin;
        private int age;
        private boolean launched;
        private boolean finished;

        private Meteor(long launchAt, LivingEntity target, Vec3 fallback) {
            this.launchAt = launchAt;
            this.target = target;
            this.fallback = fallback;
        }
    }
}
