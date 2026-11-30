package com.apocalypse.mod;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class AbilityManager {
    private static final Map<UUID, Map<GemId, Long>> COOLDOWNS = new HashMap<>();
    private static final Set<UUID> COOLDOWN_BYPASS = new HashSet<>();
    private AbilityManager() {}

    public static boolean tryActivate(ServerPlayer player, GemId gem) {
        long now = player.serverLevel().getGameTime();
        long readyAt = COOLDOWNS.getOrDefault(player.getUUID(), Map.of()).getOrDefault(gem, 0L);
        if (!COOLDOWN_BYPASS.contains(player.getUUID()) && now < readyAt) {
            long seconds = Math.max(1, (readyAt - now + 19) / 20);
            player.displayClientMessage(Component.literal(gem.displayName() + " recharging: " + seconds + "s"), true);
            return false;
        }
        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.PORTAL, player.getX(), player.getY() + 1.0, player.getZ(),
                45, 0.8, 0.8, 0.8, 0.15);
        level.playSound(null, player.blockPosition(), SoundEvents.END_PORTAL_SPAWN,
                SoundSource.PLAYERS, 0.7F, 0.8F + level.random.nextFloat() * 0.4F);
        player.displayClientMessage(Component.literal(gem.displayName() + " awakened. Full ability is under construction."), true);
        if (!COOLDOWN_BYPASS.contains(player.getUUID())) {
            COOLDOWNS.computeIfAbsent(player.getUUID(), ignored -> new HashMap<>())
                    .put(gem, now + gem.cooldownTicks());
        }
        return true;
    }
    public static void setCooldownBypass(UUID id, boolean enabled) {
        if (enabled) COOLDOWN_BYPASS.add(id); else COOLDOWN_BYPASS.remove(id);
    }
    public static void resetCooldowns(UUID id) { COOLDOWNS.remove(id); }
}
