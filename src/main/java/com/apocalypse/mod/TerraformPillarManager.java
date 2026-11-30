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

/** Staggered seismic pillars followed by a permanent 30-block collapse. */
public final class TerraformPillarManager {
    private static final int PILLAR_COUNT = 8;
    private static final int PILLAR_INTERVAL_TICKS = 4;
    private static final int FIRST_PILLAR_DELAY_TICKS = 4;
    private static final int COLLAPSE_DELAY_TICKS = 10;
    private static final double FIELD_RADIUS = 50.0;
    private static final double PILLAR_RADIUS = 7.0;
    private static final double COLLAPSE_RADIUS = 30.0;
    private static final float FIELD_DAMAGE = 8.0F;
    private static final float PILLAR_DAMAGE = 22.0F;
    private static final float COLLAPSE_DAMAGE = 30.0F;
    private static final int MAX_ACTIVE_ERUPTIONS = 3;

    private static final List<Eruption> ERUPTIONS = new ArrayList<>();

    private TerraformPillarManager() {}

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> tick());
    }

    public static boolean launchEruption(ServerPlayer owner, Vec3 center) {
        if (owner == null || center == null || !center.isFinite()
                || ERUPTIONS.size() >= MAX_ACTIVE_ERUPTIONS) {
            return false;
        }

        ServerLevel level = owner.level();
        // Queue first so a saturated terrain queue never consumes the cooldown.
        if (!ApocalypseDestructionQueue.queueSphere(level, center, COLLAPSE_RADIUS, owner, false)) {
            owner.displayClientMessage(Component.literal(
                    "Terraform cannot open the collapse zone: the terrain queue is full."), true);
            return false;
        }

        AABB field = bounds(center, FIELD_RADIUS);
        List<LivingEntity> targets = new ArrayList<>(level.getEntitiesOfClass(
                LivingEntity.class, field,
                entity -> entity.isAlive()
                        && entity.distanceToSqr(center) <= FIELD_RADIUS * FIELD_RADIUS
                        && !ApocalypseDestruction.isProtected(owner, entity)));
        targets.sort((a, b) -> Double.compare(a.distanceToSqr(center), b.distanceToSqr(center)));

        // The opening quake reaches the whole 50-block field, but is deliberately
        // lighter than the pillars and final collapse.
        int fieldHits = 0;
        for (LivingEntity target : targets) {
            if (target.hurtServer(level, level.damageSources().playerAttack(owner), FIELD_DAMAGE)) {
                fieldHits++;
            }
            target.addDeltaMovement(new Vec3(0.0, 0.42, 0.0));
        }

        List<Pillar> pillars = new ArrayList<>(PILLAR_COUNT);
        long now = level.getGameTime();
        for (int i = 0; i < PILLAR_COUNT; i++) {
            LivingEntity target = i < targets.size() ? targets.get(i) : null;
            double angle = Math.PI * 2.0 * i / PILLAR_COUNT;
            double distance = 12.0 + (i % 3) * 5.0;
            Vec3 fallback = center.add(Math.cos(angle) * distance, 0.0,
                    Math.sin(angle) * distance);
            pillars.add(new Pillar(now + FIRST_PILLAR_DELAY_TICKS
                    + (long) i * PILLAR_INTERVAL_TICKS, target, fallback));
        }

        ERUPTIONS.add(new Eruption(level, owner, center, pillars, now, fieldHits));
        level.sendParticles(ParticleTypes.CLOUD,
                center.x, center.y + 0.5, center.z, 180,
                14.0, 1.4, 14.0, 0.18);
        level.sendParticles(ParticleTypes.POOF,
                center.x, center.y + 0.5, center.z, 85,
                10.0, 1.0, 10.0, 0.12);
        level.playSound(null, BlockPos.containing(center), SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.PLAYERS, 2.8F, 0.48F);
        owner.displayClientMessage(Component.literal(
                "TERRAFORM // WORLD'S END — seismic field established; eight pillars rising."), true);
        return true;
    }

    private static void tick() {
        Iterator<Eruption> iterator = ERUPTIONS.iterator();
        while (iterator.hasNext()) {
            Eruption eruption = iterator.next();
            if (!eruption.owner.isAlive() || eruption.owner.isRemoved()
                    || eruption.owner.level() != eruption.level) {
                iterator.remove();
                continue;
            }

            long now = eruption.level.getGameTime();
            while (eruption.nextPillar < PILLAR_COUNT
                    && now >= eruption.pillars.get(eruption.nextPillar).strikeAt) {
                raisePillar(eruption, eruption.pillars.get(eruption.nextPillar));
                eruption.nextPillar++;
            }

            long collapseAt = eruption.startTick + FIRST_PILLAR_DELAY_TICKS
                    + (long) (PILLAR_COUNT - 1) * PILLAR_INTERVAL_TICKS + COLLAPSE_DELAY_TICKS;
            if (eruption.nextPillar >= PILLAR_COUNT && now >= collapseAt) {
                collapse(eruption);
                iterator.remove();
            }
        }
    }

    private static void raisePillar(Eruption eruption, Pillar pillar) {
        Vec3 point = resolvePillarPosition(eruption, pillar);
        ServerLevel level = eruption.level;
        ServerPlayer owner = eruption.owner;

        AABB area = bounds(point, PILLAR_RADIUS);
        int hits = 0;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                entity -> entity.isAlive()
                        && entity.distanceToSqr(point) <= PILLAR_RADIUS * PILLAR_RADIUS)) {
            if (ApocalypseDestruction.isProtected(owner, target)) continue;
            if (target.hurtServer(level, level.damageSources().playerAttack(owner), PILLAR_DAMAGE)) {
                hits++;
            }
            Vec3 away = target.position().subtract(point);
            if (away.lengthSqr() < 1.0E-5) away = new Vec3(0.0, 0.0, 1.0);
            target.addDeltaMovement(away.normalize().scale(0.65).add(0.0, 1.0, 0.0));
        }

        // Stacked dust columns give the impression of stone pillars erupting
        // without leaving temporary or client-desynchronised blocks behind.
        for (int y = 0; y <= 14; y += 2) {
            level.sendParticles(ParticleTypes.CLOUD,
                    point.x, point.y + y, point.z, 18,
                    1.15, 0.6, 1.15, 0.09);
            level.sendParticles(ParticleTypes.POOF,
                    point.x, point.y + y, point.z, 7,
                    0.65, 0.45, 0.65, 0.06);
        }
        level.playSound(null, BlockPos.containing(point), SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.PLAYERS, 1.4F, 0.62F + level.random.nextFloat() * 0.12F);
        eruption.pillarsLanded++;
        eruption.pillarHits += hits;
    }

    private static Vec3 resolvePillarPosition(Eruption eruption, Pillar pillar) {
        LivingEntity target = pillar.target;
        if (target == null || !target.isAlive() || target.isRemoved()
                || target.level() != eruption.level
                || ApocalypseDestruction.isProtected(eruption.owner, target)
                || target.distanceToSqr(eruption.center) > FIELD_RADIUS * FIELD_RADIUS) {
            pillar.target = null;
            return pillar.fallback;
        }
        return target.position();
    }

    private static void collapse(Eruption eruption) {
        ServerLevel level = eruption.level;
        ServerPlayer owner = eruption.owner;
        int hits = ApocalypseDestruction.damageUnprotectedEntities(
                level, eruption.center, COLLAPSE_RADIUS, owner, COLLAPSE_DAMAGE);

        AABB area = bounds(eruption.center, COLLAPSE_RADIUS);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                entity -> entity.isAlive()
                        && entity.distanceToSqr(eruption.center) <= COLLAPSE_RADIUS * COLLAPSE_RADIUS)) {
            if (ApocalypseDestruction.isProtected(owner, target)) continue;
            Vec3 away = target.position().subtract(eruption.center);
            if (away.lengthSqr() < 1.0E-5) away = new Vec3(0.0, 1.0, 0.0);
            target.addDeltaMovement(away.normalize().scale(1.35).add(0.0, 0.55, 0.0));
        }

        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                eruption.center.x, eruption.center.y, eruption.center.z, 2,
                1.2, 0.8, 1.2, 0.0);
        level.sendParticles(ParticleTypes.CLOUD,
                eruption.center.x, eruption.center.y, eruption.center.z, 260,
                15.0, 4.0, 15.0, 0.25);
        level.sendParticles(ParticleTypes.POOF,
                eruption.center.x, eruption.center.y, eruption.center.z, 140,
                11.0, 3.0, 11.0, 0.18);
        level.playSound(null, BlockPos.containing(eruption.center),
                SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 5.0F, 0.42F);
        owner.displayClientMessage(Component.literal(
                "WORLD'S END // " + eruption.pillarsLanded + " pillars; "
                        + eruption.pillarHits + " pillar hits; " + hits + " collapse hits."), true);
    }

    private static AABB bounds(Vec3 center, double radius) {
        return new AABB(center.x - radius, center.y - radius, center.z - radius,
                center.x + radius, center.y + radius, center.z + radius);
    }

    private static final class Eruption {
        private final ServerLevel level;
        private final ServerPlayer owner;
        private final Vec3 center;
        private final List<Pillar> pillars;
        private final long startTick;
        private final int fieldHits;
        private int nextPillar;
        private int pillarsLanded;
        private int pillarHits;

        private Eruption(ServerLevel level, ServerPlayer owner, Vec3 center,
                         List<Pillar> pillars, long startTick, int fieldHits) {
            this.level = level;
            this.owner = owner;
            this.center = center;
            this.pillars = pillars;
            this.startTick = startTick;
            this.fieldHits = fieldHits;
        }
    }

    private static final class Pillar {
        private final long strikeAt;
        private LivingEntity target;
        private final Vec3 fallback;

        private Pillar(long strikeAt, LivingEntity target, Vec3 fallback) {
            this.strikeAt = strikeAt;
            this.target = target;
            this.fallback = fallback;
        }
    }
}
