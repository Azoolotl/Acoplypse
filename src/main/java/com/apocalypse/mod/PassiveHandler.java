package com.apocalypse.mod;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;

public final class PassiveHandler {
    private PassiveHandler() {}
    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 20 != 0) return;
            for (var level : server.getAllLevels()) {
                for (ServerPlayer player : level.players()) applyOffhandPassive(player, player.getOffhandItem());
            }
        });
    }
    private static void applyOffhandPassive(ServerPlayer player, ItemStack offhand) {
        if (!(offhand.getItem() instanceof GemItem gem)) return;
        switch (gem.gemId()) {
            case VOIDHEART -> effect(player, MobEffects.RESISTANCE, 1);
            case PYROCLASM -> {
                effect(player, MobEffects.FIRE_RESISTANCE, 0);
                effect(player, MobEffects.STRENGTH, 1);
            }
            case TEMPEST -> {
                effect(player, MobEffects.SPEED, 2);
                effect(player, MobEffects.JUMP_BOOST, 1);
            }
            case TERRAFORM -> {
                effect(player, MobEffects.RESISTANCE, 1);
                effect(player, MobEffects.REGENERATION, 1);
            }
            case FROSTBANE -> {
                effect(player, MobEffects.RESISTANCE, 1);
                // The Frostbane bearer is immune to the normal Slowness effect.
                player.removeEffect(MobEffects.SLOWNESS);
            }
            case SOLARIS -> {
                effect(player, MobEffects.REGENERATION, 1);
                effect(player, MobEffects.NIGHT_VISION, 0);
                effect(player, MobEffects.STRENGTH, 1);
            }
        }
    }
    private static void effect(ServerPlayer player,
            net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect, int amplifier) {
        player.addEffect(new MobEffectInstance(effect, 45, amplifier, true, false, true));
    }
}
