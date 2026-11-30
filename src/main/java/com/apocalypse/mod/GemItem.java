package com.apocalypse.mod;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;

public final class GemItem extends Item {
    private final GemId gemId;
    public GemItem(GemId gemId, Properties properties) {
        super(properties);
        this.gemId = gemId;
    }
    public GemId gemId() { return gemId; }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
            AbilityManager.tryActivate(serverPlayer, gemId);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() == null || !context.getPlayer().isShiftKeyDown()) return InteractionResult.PASS;
        if (!context.getLevel().isClientSide() && context.getPlayer() instanceof ServerPlayer serverPlayer) {
            AbilityManager.tryActivate(serverPlayer, gemId);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.literal(gemId.displayName());
    }
}
