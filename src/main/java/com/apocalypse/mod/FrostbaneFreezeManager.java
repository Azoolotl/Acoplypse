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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Absolute Zero: a wide freeze field that culminates in a radial shatter wave. */
public final class FrostbaneFreezeManager {
    private static final double FREEZE_RADIUS = 45.0;
    private static final int FREEZE_DURATION_TICKS = 100;
    private static final int SLOWNESS_AMPLIFIER = 5;
    private static final float SHATTER_DAMAGE = 32.0F;
    private static final int MAX_ACTIVE_FREEZES = 3;

    private static final List<FreezeEvent> FREEZES = new ArrayList<>();

    private FrostbaneFreezeManager() {}

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> tick());
    }

    public static boolean activateAbsoluteZero(ServerPlayer owner) {
        if (owner == null || !owner.isAlive() || owner.isRemoved()
                || FREEZES.size() >= MAX_ACTIVE_FREEZES) {
            return false;
        }

        ServerLevel level = owner.level();
        Vec3 center = owner.position();
        AABB bounds = bounds(center, FREEZE_RADIUS);
        List<LivingEntity> frozen = new ArrayList<>();
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, bounds,
                entity -> entity.isAlive()
                        && entity.distanceToSqr(center) <= FREEZE_RADIUS * FREEZE_RADIUS
                        && !ApocalypseDestruction.isProtected(owner, entity))) {
            target.addEffect(new MobEffectInstance(
                    MobEffects.SLOWNESS, FREEZE_DURATION_TICKS, SLOWNESS_AMPLIFIER,
                    false, true, true));
            frozen.add(target);
        }

        long now = level.getGameTime();
        FREEZES.add(new FreezeEvent(level, owner, center, frozen, now));
        level.sendParticles(ParticleTypes.SNOWFLAKE,
                center.x, center.y + 1.0, center.z, 240,
                10.0, 4.0, 10.0, 0.13);
        level.sendParticles(ParticleTypes.END_ROD,
                center.x, center.y + 1.0, center.z, 70,
                5.0, 2.0, 5.0, 0.05);
        level.playSound(null, BlockPos.containing(center), SoundEvents.GLASS_BREAK,
                SoundSource.PLAYERS, 2.2F, 0.55F);
        owner.displayClientMessage(Component.literal(
                "FROSTBANE // ABSOLUTE ZERO — " + frozen.size() + " entities frozen; shatter in five seconds."), true);
        return true;
    }

    private static void tick() {
        Iterator<FreezeEvent> iterator = FREEZES.iterator();
        while (iterator.hasNext()) {
            FreezeEvent event = iterator.next();
            if (!event.owner.isAlive() || event.owner.isRemoved()
                    || event.owner.level() != event.level) {
                iterator.remove();
                continue;
            }

            long elapsed = event.level.getGameTime() - event.startTick;
            if (elapsed < FREEZE_DURATION_TICKS && elapsed % 10 == 0) {
                emitExpandingIceRing(event, Math.min(1.0, elapsed / (double) FREEZE_DURATION_TICKS));
            }
            if (elapsed >= FREEZE_DURATION_TICKS) {
                shatter(event);
                iterator.remove();
            }
        }
    }

    private static void emitExpandingIceRing(FreezeEvent event, double progress) {
        double radius = Math.max(2.0, FREEZE_RADIUS * progress);
        for (int i = 0; i < 24; i++) {
            double angle = Math.PI * 2.0 * i / 24.0;
            double x = event.center.x + Math.cos(angle) * radius;
            double z = event.center.z + Math.sin(angle) * radius;
            event.level.sendParticles(ParticleTypes.SNOWFLAKE,
                    x, event.center.y + 0.15, z, 5, 0.35, 0.5, 0.35, 0.025);
            event.level.sendParticles(ParticleTypes.END_ROD,
                    x, event.center.y + 0.8, z, 2, 0.18, 0.9, 0.18, 0.025);
        }
    }

    private static void shatter(FreezeEvent event) {
        ServerLevel level = event.level;
        ServerPlayer owner = event.owner;
        int hit = 0;

        for (LivingEntity target : event.frozenTargets) {
            if (!target.isAlive() || target.isRemoved() || target.level() != level
                    || ApocalypseDestruction.isProtected(owner, target)) {
                continue;
            }

            if (target.hurtServer(level, level.damageSources().playerAttack(owner), SHATTER_DAMAGE)) {
                hit++;
            }
            Vec3 away = target.position().subtract(event.center);
            if (away.lengthSqr() < 1.0E-5) away = new Vec3(0.0, 1.0, 0.0);
            target.addDeltaMovement(away.normalize().scale(1.5).add(0.0, 0.45, 0.0));
            level.sendParticles(ParticleTypes.SNOWFLAKE,
                    target.getX(), target.getY() + 1.0, target.getZ(),
                    55, 1.1, 1.2, 1.1, 0.12);
            level.sendParticles(ParticleTypes.END_ROD,
                    target.getX(), target.getY() + 1.0, target.getZ(),
                    18, 0.65, 0.8, 0.65, 0.04);
        }

        level.sendParticles(ParticleTypes.SNOWFLAKE,
                event.center.x, event.center.y + 1.0, event.center.z,
                360, 18.0, 7.0, 18.0, 0.22);
        level.sendParticles(ParticleTypes.CLOUD,
                event.center.x, event.center.y + 0.5, event.center.z,
                180, 14.0, 3.0, 14.0, 0.18);
        level.playSound(null, BlockPos.containing(event.center), SoundEvents.GLASS_BREAK,
                SoundSource.PLAYERS, 4.0F, 0.45F);
        owner.displayClientMessage(Component.literal(
                "ABSOLUTE ZERO // shatter wave released; " + hit + " targets shattered."), true);
    }

    private static AABB bounds(Vec3 center, double radius) {
        return new AABB(center.x - radius, center.y - radius, center.z - radius,
                center.x + radius, center.y + radius, center.z + radius);
    }

    private static final class FreezeEvent {
        private final ServerLevel level;
        private final ServerPlayer owner;
        private final Vec3 center;
        private final List<LivingEntity> frozenTargets;
        private final long startTick;

        private FreezeEvent(ServerLevel level, ServerPlayer owner, Vec3 center,
                            List<LivingEntity> frozenTargets, long startTick) {
            this.level = level;
            this.owner = owner;
            this.center = center;
            this.frozenTargets = frozenTargets;
            this.startTick = startTick;
        }
    }
}
