package com.apocalypse.mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Server-side guardian encounters built on vanilla hostile mob AI.
 * Each guardian has a custom identity, tuned attributes, a boss bar,
 * three health phases, and a signature pulse attack.
 */
public final class GuardianManager {
    private static final Map<UUID, Encounter> ENCOUNTERS = new HashMap<>();
    private static final double TRACK_RADIUS = 96.0;
    private static final int ATTACK_INTERVAL_TICKS = 100;

    private GuardianManager() {}

    public enum Guardian {
        VORTHAX("vorthax", "Vorthax, the Void Sovereign", EntityType.WITHER,
                900.0, 0.34, 28.0, 0.65, BossEvent.BossBarColor.PURPLE, ParticleTypes.PORTAL),
        IGNIVAR("ignivar", "Ignivar, the Cinder Tyrant", EntityType.BLAZE,
                650.0, 0.38, 22.0, 0.35, BossEvent.BossBarColor.RED, ParticleTypes.FLAME),
        RAIJIN("raijin", "Raijin, the Stormforged", EntityType.WARDEN,
                1000.0, 0.32, 32.0, 0.9, BossEvent.BossBarColor.BLUE, ParticleTypes.ELECTRIC_SPARK),
        TERRAGORN("terragorn", "Terragorn, the Worldbreaker", EntityType.RAVAGER,
                850.0, 0.30, 30.0, 0.85, BossEvent.BossBarColor.GREEN, ParticleTypes.CLOUD),
        GLACIUS("glacius", "Glacius, the Absolute", EntityType.STRAY,
                600.0, 0.36, 20.0, 0.4, BossEvent.BossBarColor.WHITE, ParticleTypes.SNOWFLAKE),
        SOLARIUS("solarius", "Solarius, the Star Eater", EntityType.EVOKER,
                700.0, 0.35, 24.0, 0.5, BossEvent.BossBarColor.YELLOW, ParticleTypes.END_ROD);

        private final String id;
        private final String title;
        private final EntityType<? extends Mob> entityType;
        private final double health;
        private final double speed;
        private final double attack;
        private final double knockbackResistance;
        private final BossEvent.BossBarColor color;
        private final net.minecraft.core.particles.ParticleOptions particle;

        Guardian(String id, String title, EntityType<? extends Mob> entityType,
                 double health, double speed, double attack, double knockbackResistance,
                 BossEvent.BossBarColor color, net.minecraft.core.particles.ParticleOptions particle) {
            this.id = id;
            this.title = title;
            this.entityType = entityType;
            this.health = health;
            this.speed = speed;
            this.attack = attack;
            this.knockbackResistance = knockbackResistance;
            this.color = color;
            this.particle = particle;
        }

        public String id() { return id; }
        public String title() { return title; }

        public static Guardian fromId(String id) {
            for (Guardian guardian : values()) {
                if (guardian.id.equalsIgnoreCase(id)) return guardian;
            }
            return null;
        }
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(GuardianManager::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> clear(server));
    }

    public static boolean spawn(ServerLevel level, Vec3 position, Guardian guardian) {
        if (level == null || position == null || !position.isFinite() || guardian == null) return false;
        Mob mob = guardian.entityType.create(level, EntitySpawnReason.COMMAND);
        if (mob == null) return false;

        mob.setPos(position.x, position.y, position.z);
        mob.setYRot(level.random.nextFloat() * 360.0F);
        mob.setXRot(0.0F);
        mob.setCustomName(Component.literal(guardian.title));
        mob.setCustomNameVisible(true);
        mob.setPersistenceRequired();
        mob.setGlowingTag(true);
        mob.addTag("apocalypse_guardian");
        mob.addTag("apocalypse_guardian_" + guardian.id);
        setAttribute(mob, Attributes.MAX_HEALTH, guardian.health);
        setAttribute(mob, Attributes.ATTACK_DAMAGE, guardian.attack);
        setAttribute(mob, Attributes.MOVEMENT_SPEED, guardian.speed);
        setAttribute(mob, Attributes.KNOCKBACK_RESISTANCE, guardian.knockbackResistance);
        setAttribute(mob, Attributes.FOLLOW_RANGE, 64.0);
        mob.setHealth((float) guardian.health);

        if (!level.addFreshEntity(mob)) return false;

        ServerBossEvent bar = new ServerBossEvent(
                Component.literal(guardian.title), guardian.color, BossEvent.BossBarOverlay.NOTCHED_10);
        bar.setProgress(1.0F);
        ENCOUNTERS.put(mob.getUUID(), new Encounter(mob, guardian, bar, level.getGameTime()));
        level.sendParticles(guardian.particle, position.x, position.y + 1.0, position.z,
                180, 3.0, 2.0, 3.0, 0.18);
        level.playSound(null, BlockPos.containing(position),
                net.minecraft.sounds.SoundEvents.WITHER_SPAWN,
                net.minecraft.sounds.SoundSource.HOSTILE, 3.0F, 0.8F);
        return true;
    }

    public static int activeCount() {
        return ENCOUNTERS.size();
    }

    public static int despawnAll() {
        int removed = 0;
        for (Encounter encounter : ENCOUNTERS.values()) {
            encounter.bossBar.removeAllPlayers();
            if (encounter.boss.isAlive()) encounter.boss.discard();
            removed++;
        }
        ENCOUNTERS.clear();
        return removed;
    }

    private static void tick(MinecraftServer server) {
        Iterator<Map.Entry<UUID, Encounter>> iterator = ENCOUNTERS.entrySet().iterator();
        while (iterator.hasNext()) {
            Encounter encounter = iterator.next().getValue();
            Mob boss = encounter.boss;
            if (boss.isRemoved() || !boss.isAlive()) {
                encounter.bossBar.removeAllPlayers();
                if (boss.level() instanceof ServerLevel level) {
                    level.sendParticles(ParticleTypes.EXPLOSION,
                            boss.getX(), boss.getY() + 1.0, boss.getZ(),
                            65, 2.5, 2.0, 2.5, 0.12);
                    level.playSound(null, boss.blockPosition(),
                            net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(),
                            net.minecraft.sounds.SoundSource.HOSTILE, 3.0F, 0.7F);
                    for (ServerPlayer player : level.players()) {
                        if (player.distanceToSqr(boss) <= TRACK_RADIUS * TRACK_RADIUS) {
                            player.displayClientMessage(Component.literal(
                                    encounter.guardian.title + " has been defeated!"), false);
                        }
                    }
                }
                iterator.remove();
                continue;
            }

            float progress = Math.max(0.0F, Math.min(1.0F, boss.getHealth() / boss.getMaxHealth()));
            encounter.bossBar.setProgress(progress);
            updateViewers(server, encounter);

            int phase = progress > 0.66F ? 1 : progress > 0.33F ? 2 : 3;
            if (phase > encounter.phase) {
                encounter.phase = phase;
                enterPhase(encounter, phase);
            }

            long now = boss.level().getGameTime();
            if (now - encounter.lastAttackTick >= ATTACK_INTERVAL_TICKS) {
                encounter.lastAttackTick = now;
                signatureAttack(encounter);
            }
        }
    }

    private static void updateViewers(MinecraftServer server, Encounter encounter) {
        Mob boss = encounter.boss;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            boolean shouldSee = player.level() == boss.level()
                    && player.distanceToSqr(boss) <= TRACK_RADIUS * TRACK_RADIUS;
            boolean currentlySees = encounter.viewers.contains(player.getUUID());
            if (shouldSee && !currentlySees) {
                encounter.bossBar.addPlayer(player);
                encounter.viewers.add(player.getUUID());
            } else if (!shouldSee && currentlySees) {
                encounter.bossBar.removePlayer(player);
                encounter.viewers.remove(player.getUUID());
            }
        }
    }

    private static void enterPhase(Encounter encounter, int phase) {
        Mob boss = encounter.boss;
        if (phase == 2) {
            multiplyAttribute(boss, Attributes.MOVEMENT_SPEED, 1.15);
            multiplyAttribute(boss, Attributes.ATTACK_DAMAGE, 1.2);
        } else if (phase == 3) {
            multiplyAttribute(boss, Attributes.MOVEMENT_SPEED, 1.2);
            multiplyAttribute(boss, Attributes.ATTACK_DAMAGE, 1.25);
            boss.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 20 * 12, 1, false, true));
        }

        if (boss.level() instanceof ServerLevel level) {
            level.sendParticles(encounter.guardian.particle,
                    boss.getX(), boss.getY() + 1.0, boss.getZ(),
                    phase == 3 ? 150 : 90, 2.0, 1.5, 2.0, 0.16);
            level.playSound(null, boss.blockPosition(),
                    net.minecraft.sounds.SoundEvents.WITHER_HURT,
                    net.minecraft.sounds.SoundSource.HOSTILE, 2.2F, phase == 3 ? 0.55F : 0.85F);
            for (ServerPlayer player : level.players()) {
                if (player.distanceToSqr(boss) <= TRACK_RADIUS * TRACK_RADIUS) {
                    player.displayClientMessage(Component.literal(
                            encounter.guardian.title + " enters phase " + phase + "!"), true);
                }
            }
        }
    }

    private static void signatureAttack(Encounter encounter) {
        Mob boss = encounter.boss;
        if (!(boss.level() instanceof ServerLevel level)) return;
        double radius = encounter.phase == 3 ? 15.0 : 11.0;
        float damage = (float) (encounter.guardian.attack * (encounter.phase == 3 ? 0.8 : 0.55));
        AABB bounds = new AABB(
                boss.getX() - radius, boss.getY() - radius, boss.getZ() - radius,
                boss.getX() + radius, boss.getY() + radius, boss.getZ() + radius);
        int hits = 0;

        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, bounds,
                target -> target.isAlive() && target.distanceToSqr(boss) <= radius * radius)) {
            if (player.hurtServer(level, level.damageSources().mobAttack(boss), damage)) hits++;
            applySignatureEffect(encounter.guardian, player, encounter.phase);
            Vec3 away = player.position().subtract(boss.position());
            if (away.lengthSqr() < 1.0E-5) away = new Vec3(0.0, 1.0, 0.0);
            player.addDeltaMovement(away.normalize().scale(encounter.phase == 3 ? 1.4 : 0.8)
                    .add(0.0, encounter.phase == 3 ? 0.75 : 0.35, 0.0));
        }

        level.sendParticles(encounter.guardian.particle,
                boss.getX(), boss.getY() + 1.0, boss.getZ(),
                encounter.phase == 3 ? 120 : 70, radius * 0.45, 1.6, radius * 0.45, 0.12);
        level.playSound(null, boss.blockPosition(),
                net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(),
                net.minecraft.sounds.SoundSource.HOSTILE,
                encounter.phase == 3 ? 2.5F : 1.6F, encounter.phase == 3 ? 0.6F : 0.9F);
        if (hits > 0) {
            for (ServerPlayer player : level.players()) {
                if (player.distanceToSqr(boss) <= TRACK_RADIUS * TRACK_RADIUS) {
                    player.displayClientMessage(Component.literal(
                            encounter.guardian.title + " unleashes its signature attack!"), true);
                    break;
                }
            }
        }
    }

    private static void applySignatureEffect(Guardian guardian, ServerPlayer player, int phase) {
        int duration = phase == 3 ? 100 : 60;
        switch (guardian) {
            case VORTHAX -> player.addEffect(new MobEffectInstance(MobEffects.WITHER, duration, phase == 3 ? 1 : 0));
            case IGNIVAR -> {
                player.igniteForSeconds(phase == 3 ? 5.0F : 3.0F);
                player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, duration, 0));
            }
            case RAIJIN -> player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, duration, 0));
            case TERRAGORN -> player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, duration, 1));
            case GLACIUS -> {
                player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, duration, phase == 3 ? 3 : 1));
                player.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, duration, 1));
            }
            case SOLARIUS -> player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, duration, 0));
        }
    }

    private static void setAttribute(Mob mob,
            net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute,
            double value) {
        AttributeInstance instance = mob.getAttribute(attribute);
        if (instance != null) instance.setBaseValue(value);
    }

    private static void multiplyAttribute(Mob mob,
            net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute,
            double multiplier) {
        AttributeInstance instance = mob.getAttribute(attribute);
        if (instance != null) instance.setBaseValue(instance.getBaseValue() * multiplier);
    }

    private static void clear(MinecraftServer server) {
        for (Encounter encounter : ENCOUNTERS.values()) encounter.bossBar.removeAllPlayers();
        ENCOUNTERS.clear();
    }

    private static final class Encounter {
        private final Mob boss;
        private final Guardian guardian;
        private final ServerBossEvent bossBar;
        private final java.util.Set<UUID> viewers = new java.util.HashSet<>();
        private int phase = 1;
        private long lastAttackTick;

        private Encounter(Mob boss, Guardian guardian, ServerBossEvent bossBar, long now) {
            this.boss = boss;
            this.guardian = guardian;
            this.bossBar = bossBar;
            this.lastAttackTick = now;
        }
    }
}
