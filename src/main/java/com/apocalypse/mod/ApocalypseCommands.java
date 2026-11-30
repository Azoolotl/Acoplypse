package com.apocalypse.mod;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public final class ApocalypseCommands {
    private ApocalypseCommands() {}

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            var give = Commands.literal("give")
                    .then(Commands.argument("player", EntityArgument.player())
                            .then(Commands.argument("gem", StringArgumentType.word())
                                    .executes(context -> {
                                        ServerPlayer player = EntityArgument.getPlayer(context, "player");
                                        GemId gem = GemId.fromId(StringArgumentType.getString(context, "gem"));
                                        if (gem == null) {
                                            context.getSource().sendFailure(Component.literal(
                                                    "Unknown gem. Valid: voidheart, pyroclasm, tempest, terraform, frostbane, solaris."));
                                            return 0;
                                        }
                                        player.getInventory().placeItemBackInInventory(
                                                new ItemStack(ApocalypseItems.get(gem)));
                                        context.getSource().sendSuccess(() -> Component.literal(
                                                "Gave " + gem.displayName() + " to " + player.getName().getString()), true);
                                        return 1;
                                    })));

            var giveAll = Commands.literal("giveall")
                    .then(Commands.argument("player", EntityArgument.player())
                            .executes(context -> {
                                ServerPlayer player = EntityArgument.getPlayer(context, "player");
                                for (GemId gem : GemId.values()) {
                                    player.getInventory().placeItemBackInInventory(
                                            new ItemStack(ApocalypseItems.get(gem)));
                                }
                                context.getSource().sendSuccess(() -> Component.literal(
                                        "Gave all six APOCALYPSE gems to " + player.getName().getString()), true);
                                return 1;
                            }));

            var noCooldown = Commands.literal("nocooldown")
                    .then(Commands.argument("player", EntityArgument.player())
                            .then(Commands.argument("enabled", BoolArgumentType.bool())
                                    .executes(context -> {
                                        ServerPlayer player = EntityArgument.getPlayer(context, "player");
                                        boolean enabled = BoolArgumentType.getBool(context, "enabled");
                                        AbilityManager.setCooldownBypass(player.getUUID(), enabled);
                                        context.getSource().sendSuccess(() -> Component.literal(
                                                "Cooldown bypass " + (enabled ? "enabled" : "disabled")
                                                        + " for " + player.getName().getString()), true);
                                        return 1;
                                    })));

            var cooldownReset = Commands.literal("cooldownreset")
                    .then(Commands.argument("player", EntityArgument.player())
                            .executes(context -> {
                                ServerPlayer player = EntityArgument.getPlayer(context, "player");
                                AbilityManager.resetCooldowns(player.getUUID());
                                context.getSource().sendSuccess(() -> Component.literal(
                                        "Reset APOCALYPSE cooldowns for " + player.getName().getString()), true);
                                return 1;
                            }));

            var pending = Commands.literal("pending")
                    .executes(context -> {
                        int count = ApocalypseDestructionQueue.pendingTasks();
                        context.getSource().sendSuccess(() ->
                                Component.literal("Pending terrain effects: " + count), false);
                        return count;
                    });

            // Development-only commands. These permanently remove eligible terrain.
            var sphereTest = Commands.literal("sphere")
                    .then(Commands.argument("radius", DoubleArgumentType.doubleArg(1.0, 30.0))
                            .executes(context -> {
                                ServerPlayer player = context.getSource().getPlayerOrException();
                                double radius = DoubleArgumentType.getDouble(context, "radius");
                                Vec3 center = player.getEyePosition().add(player.getLookAngle().scale(8.0));
                                boolean accepted = ApocalypseDestructionQueue.queueSphere(
                                        player.level(), center, radius, player, false);
                                if (!accepted) {
                                    context.getSource().sendFailure(Component.literal(
                                            "Could not queue the blast. The terrain queue may be full."));
                                    return 0;
                                }
                                context.getSource().sendSuccess(() -> Component.literal(
                                        "Queued a permanent " + radius
                                                + "-block sphere. Use /apocalypse pending to track it."), true);
                                return 1;
                            }));

            var shockwaveTest = Commands.literal("shockwave")
                    .then(Commands.argument("length", DoubleArgumentType.doubleArg(1.0, 64.0))
                            .then(Commands.argument("width", DoubleArgumentType.doubleArg(1.0, 24.0))
                                    .executes(context -> {
                                        ServerPlayer player = context.getSource().getPlayerOrException();
                                        double length = DoubleArgumentType.getDouble(context, "length");
                                        double width = DoubleArgumentType.getDouble(context, "width");
                                        Vec3 start = player.getEyePosition().add(
                                                player.getLookAngle().scale(3.0));
                                        boolean accepted = ApocalypseDestructionQueue.queueShockwave(
                                                player.level(), start, player.getLookAngle(),
                                                length, width, player, false);
                                        if (!accepted) {
                                            context.getSource().sendFailure(Component.literal(
                                                    "Could not queue the shockwave. The terrain queue may be full."));
                                            return 0;
                                        }
                                        context.getSource().sendSuccess(() -> Component.literal(
                                                "Queued a permanent " + length + "-block shockwave ("
                                                        + width + " blocks wide)."), true);
                                        return 1;
                                    })));

            var test = Commands.literal("test")
                    .then(sphereTest)
                    .then(shockwaveTest);

            var guardianSpawn = Commands.literal("spawn")
                    .then(Commands.argument("guardian", StringArgumentType.word())
                            .executes(context -> {
                                ServerPlayer player = context.getSource().getPlayerOrException();
                                GuardianManager.Guardian guardian = GuardianManager.Guardian.fromId(
                                        StringArgumentType.getString(context, "guardian"));
                                if (guardian == null) {
                                    context.getSource().sendFailure(Component.literal(
                                            "Unknown guardian. Valid: vorthax, ignivar, raijin, terragorn, glacius, solarius."));
                                    return 0;
                                }
                                Vec3 spawnAt = player.position().add(player.getLookAngle().scale(8.0));
                                if (!GuardianManager.spawn(player.level(), spawnAt, guardian)) {
                                    context.getSource().sendFailure(Component.literal("Could not spawn that guardian here."));
                                    return 0;
                                }
                                context.getSource().sendSuccess(() -> Component.literal(
                                        "Summoned " + guardian.title() + "."), true);
                                return 1;
                            }));

            var guardianDespawn = Commands.literal("despawnall")
                    .executes(context -> {
                        int removed = GuardianManager.despawnAll();
                        context.getSource().sendSuccess(() -> Component.literal(
                                "Removed " + removed + " tracked guardian encounters."), true);
                        return removed;
                    });

            var guardian = Commands.literal("guardian")
                    .then(guardianSpawn)
                    .then(guardianDespawn);

            dispatcher.register(Commands.literal("apocalypse")
                    .requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                    .then(give)
                    .then(giveAll)
                    .then(noCooldown)
                    .then(cooldownReset)
                    .then(pending)
                    .then(test)
                    .then(guardian));
        });
    }
}
