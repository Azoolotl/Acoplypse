package com.apocalypse.mod;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public final class ApocalypseCommands {
    private ApocalypseCommands() {}

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(Commands.literal("apocalypse")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("give")
                    .then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("gem", StringArgumentType.word())
                            .executes(context -> {
                                ServerPlayer player = EntityArgument.getPlayer(context, "player");
                                GemId gem = GemId.fromId(StringArgumentType.getString(context, "gem"));
                                if (gem == null) {
                                    context.getSource().sendFailure(Component.literal("Unknown gem. Valid: voidheart, pyroclasm, tempest, terraform, frostbane, solaris."));
                                    return 0;
                                }
                                player.getInventory().placeItemBackInInventory(new ItemStack(ApocalypseItems.get(gem)));
                                context.getSource().sendSuccess(() -> Component.literal("Gave " + gem.displayName() + " to " + player.getName().getString()), true);
                                return 1;
                            }))))
                .then(Commands.literal("giveall")
                    .then(Commands.argument("player", EntityArgument.player())
                        .executes(context -> {
                            ServerPlayer player = EntityArgument.getPlayer(context, "player");
                            for (GemId gem : GemId.values()) player.getInventory().placeItemBackInInventory(new ItemStack(ApocalypseItems.get(gem)));
                            context.getSource().sendSuccess(() -> Component.literal("Gave all six APOCALYPSE gems to " + player.getName().getString()), true);
                            return 1;
                        })))
                .then(Commands.literal("nocooldown")
                    .then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("enabled", BoolArgumentType.bool())
                            .executes(context -> {
                                ServerPlayer player = EntityArgument.getPlayer(context, "player");
                                boolean enabled = BoolArgumentType.getBool(context, "enabled");
                                AbilityManager.setCooldownBypass(player.getUUID(), enabled);
                                context.getSource().sendSuccess(() -> Component.literal("Cooldown bypass " + (enabled ? "enabled" : "disabled") + " for " + player.getName().getString()), true);
                                return 1;
                            }))))
                .then(Commands.literal("cooldownreset")
                    .then(Commands.argument("player", EntityArgument.player())
                        .executes(context -> {
                            ServerPlayer player = EntityArgument.getPlayer(context, "player");
                            AbilityManager.resetCooldowns(player.getUUID());
                            context.getSource().sendSuccess(() -> Component.literal("Reset APOCALYPSE cooldowns for " + player.getName().getString()), true);
                            return 1;
                        })))
            )
        );
    }
}
