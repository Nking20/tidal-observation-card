package com.trs.item;

import com.trs.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

public class TidalVoucherItem extends Item {
    public enum VoucherType {
        OBSERVE,
        REDEEM,
        SPIN
    }

    private final VoucherType voucherType;
    private final int level;

    public TidalVoucherItem(VoucherType voucherType, int level) {
        super(new Item.Properties());
        this.voucherType = voucherType;
        this.level = level;
    }

    public VoucherType getVoucherType() {
        return voucherType;
    }

    public int getLevel() {
        return level;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        if (voucherType == VoucherType.SPIN) {
            tooltip.add(Component.translatable("tooltip.trs.spin_voucher.legacy").withStyle(ChatFormatting.GRAY));
        }
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (voucherType != VoucherType.SPIN) {
            return InteractionResultHolder.pass(held);
        }
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(held, true);
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.pass(held);
        }
        int added = NetworkHandler.redeemLegacySpinVoucher(serverPlayer);
        if (added <= 0) {
            NetworkHandler.showActionBar(serverPlayer, Component.translatable("message.trs.spin_voucher.full"));
            return InteractionResultHolder.fail(held);
        }
        if (!serverPlayer.getAbilities().instabuild) {
            held.shrink(1);
        }
        serverPlayer.awardStat(Stats.ITEM_USED.get(this));
        NetworkHandler.showActionBar(serverPlayer, Component.translatable("message.trs.spin_voucher.converted", added));
        return InteractionResultHolder.sidedSuccess(held, false);
    }
}
