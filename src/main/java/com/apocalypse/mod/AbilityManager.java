package com.apocalypse.mod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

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

public final class AbilityManager {
    private static final Map<UUID, Map<GemId, Long>> COOLDOWNS = new HashMap<>();
    private static final Set<UUID> COOLDOWN_BYPASS = new HashSet<>();

    private AbilityManager() {}

    public static boolean tryActivate(ServerPlayer player, GemId gem) {
        long now = player.level().getGameTime();
        long readyAt = COOLDOWNS.getOrDefault(player.getUUID(), Map.of()).getOrDefault(gem, 0L);
        boolean bypass = COOLDOWN_BYPASS.contains(player.getUUID());

        if (!bypass && now < readyAt) {
            long seconds = Math.max(1, (readyAt - now + 19) / 20);
            player.displayClientMessage(
                    Component.literal(gem.displayName() + " recharging: " + seconds + "s"), true);
            return false;
        }

        boolean activated = switch (gem) {
            case VOIDHEART -> activateVoidheartCollapse(player);
            case PYROCLASM -> activatePyroclasm(player);
            case TEMPEST -> TempestStormManager.launchStorm(player);
            case TERRAFORM -> activateTerraform(player);
            case FROSTBANE -> FrostbaneFreezeManager.activateAbsoluteZero(player);
            case SOLARIS -> activateSolarisSupernova(player);
            default -> {
                showUnderConstruction(player, gem);
                yield true;
            }
        };

        if (!activated) return false;
        if (!bypass) {
            COOLDOWNS.computeIfAbsent(player.getUUID(), ignored -> new HashMap<>())
                    .put(gem, now + gem.cooldownTicks());
        }
        return true;
    }

    /**
     * Voidheart: a distant 45-block gravity field pulls unprotected living
     * entities toward the aim point, followed by a permanent 25-block
     * implosion sphere. The caster and their scoreboard allies are immune.
     */
    private static boolean activateVoidheartCollapse(ServerPlayer player) {
        ServerLevel level = player.level();
        Vec3 center = player.getEyePosition().add(player.getLookAngle().scale(40.0));

        // Queue first: a full queue must not consume the cooldown or apply damage.
        if (!ApocalypseDestructionQueue.queueSphere(level, center, 25.0, player, false)) {
            player.displayClientMessage(
                    Component.literal("Voidheart cannot collapse space right now: destruction queue is full."), true);
            return false;
        }

        AABB pullBounds = new AABB(
                center.x - 45.0, center.y - 45.0, center.z - 45.0,
                center.x + 45.0, center.y + 45.0, center.z + 45.0);
        int pulled = 0;

        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, pullBounds,
                entity -> entity.isAlive() && entity.distanceToSqr(center) <= 45.0 * 45.0)) {
            if (ApocalypseDestruction.isProtected(player, target)) continue;

            Vec3 towardCenter = center.subtract(target.position());
            double distance = Math.max(1.0, towardCenter.length());
            double falloff = 1.0 - Math.min(1.0, distance / 45.0);
            double pullStrength = 0.35 + falloff * 1.15;
            Vec3 impulse = towardCenter.scale(pullStrength / distance).add(0.0, 0.16, 0.0);
            target.addDeltaMovement(impulse);
            pulled++;
        }

        int hit = ApocalypseDestruction.damageUnprotectedEntities(level, center, 25.0, player, 30.0F);
        level.sendParticles(ParticleTypes.PORTAL,
                center.x, center.y, center.z, 180, 9.0, 9.0, 9.0, 0.35);
        level.sendParticles(ParticleTypes.EXPLOSION,
                center.x, center.y, center.z, 35, 5.0, 5.0, 5.0, 0.25);
        level.playSound(null, BlockPos.containing(center), SoundEvents.END_PORTAL_SPAWN,
                SoundSource.PLAYERS, 2.5F, 0.55F);

        player.displayClientMessage(Component.literal(
                "VOIDHEART // COLLAPSE — pulled " + pulled + " entities; struck " + hit + "."), true);
        return true;
    }

    /** Aim a little forward so the volley can acquire targets around the chosen impact zone. */
    private static boolean activatePyroclasm(ServerPlayer player) {
        Vec3 aimPoint = player.getEyePosition().add(player.getLookAngle().scale(35.0));
        if (!PyroclasmVolleyManager.launchVolley(player, aimPoint)) {
            player.displayClientMessage(Component.literal(
                    "Pyroclasm cannot launch another volley right now."), true);
            return false;
        }
        return true;
    }

    /** Aimed seismic field with eight staggered pillars and a 30-block collapse. */
    private static boolean activateTerraform(ServerPlayer player) {
        Vec3 center = player.getEyePosition().add(player.getLookAngle().scale(35.0));
        if (!TerraformPillarManager.launchEruption(player, center)) {
            player.displayClientMessage(Component.literal(
                    "Terraform cannot raise the pillars right now."), true);
            return false;
        }
        return true;
    }

    /** A 50-block energy sphere contracts into a permanent 30-block supernova. */
    private static boolean activateSolarisSupernova(ServerPlayer player) {
        ServerLevel level = player.level();
        Vec3 center = player.position().add(0.0, 1.0, 0.0);
        double fieldRadius = 50.0;
        double coreRadius = 30.0;
        if (!ApocalypseDestructionQueue.queueSphere(level, center, coreRadius, player, false)) {
            player.displayClientMessage(Component.literal(
                    "Solaris cannot ignite the supernova: the terrain queue is full."), true);
            return false;
        }

        AABB bounds = new AABB(
                center.x - fieldRadius, center.y - fieldRadius, center.z - fieldRadius,
                center.x + fieldRadius, center.y + fieldRadius, center.z + fieldRadius);
        int fieldHits = 0;
        int coreHits = 0;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, bounds,
                entity -> entity.isAlive()
                        && entity.distanceToSqr(center) <= fieldRadius * fieldRadius)) {
            if (ApocalypseDestruction.isProtected(player, target)) continue;

            boolean inCore = target.distanceToSqr(center) <= coreRadius * coreRadius;
            float damage = inCore ? 48.0F : 18.0F;
            if (target.hurtServer(level, level.damageSources().playerAttack(player), damage)) {
                if (inCore) coreHits++;
                else fieldHits++;
            }

            Vec3 away = target.position().subtract(center);
            if (away.lengthSqr() < 1.0E-5) away = new Vec3(0.0, 1.0, 0.0);
            double strength = inCore ? 2.0 : 1.1;
            target.addDeltaMovement(away.normalize().scale(strength).add(0.0, inCore ? 0.7 : 0.25, 0.0));
        }

        level.sendParticles(ParticleTypes.END_ROD,
                center.x, center.y, center.z, 420,
                18.0, 14.0, 18.0, 0.28);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                center.x, center.y, center.z, 220,
                13.0, 10.0, 13.0, 0.12);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                center.x, center.y, center.z, 3, 1.5, 1.0, 1.5, 0.0);
        level.playSound(null, BlockPos.containing(center), SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.PLAYERS, 5.0F, 0.35F);
        player.displayClientMessage(Component.literal(
                "SOLARIS // SUPERNOVA — " + fieldHits + " field hits; " + coreHits + " core hits."), true);
        return true;
    }

    private static void showUnderConstruction(ServerPlayer player, GemId gem) {
        ServerLevel level = player.level();
        level.sendParticles(ParticleTypes.PORTAL, player.getX(), player.getY() + 1.0, player.getZ(),
                45, 0.8, 0.8, 0.8, 0.15);
        level.playSound(null, player.blockPosition(), SoundEvents.END_PORTAL_SPAWN,
                SoundSource.PLAYERS, 0.7F, 0.8F + level.random.nextFloat() * 0.4F);
        player.displayClientMessage(
                Component.literal(gem.displayName() + " awakened. Its active ability is still being built."), true);
    }

    public static void setCooldownBypass(UUID id, boolean enabled) {
        if (enabled) COOLDOWN_BYPASS.add(id);
        else COOLDOWN_BYPASS.remove(id);
    }

    public static void resetCooldowns(UUID id) {
        COOLDOWNS.remove(id);
    }
}
