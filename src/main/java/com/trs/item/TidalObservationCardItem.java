package com.trs.item;

import com.trs.data.PlayerTidalData;
import com.trs.data.TidalManager;
import com.trs.network.InteractCardPayload;
import com.trs.network.NetworkHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Implementation of the Tidal Observation Card item.
 */
public class TidalObservationCardItem extends Item {

    public TidalObservationCardItem() {
        super(new Item.Properties().stacksTo(1));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (level.isClientSide) {
            if (!player.isShiftKeyDown()) {
                PacketDistributor.sendToServer(new InteractCardPayload(0, 0, 0));
            }
            return InteractionResultHolder.sidedSuccess(held, true);
        }

        if (!(player instanceof ServerPlayer sp)) {
            return InteractionResultHolder.sidedSuccess(held, false);
        }

        PlayerTidalData data = NetworkHandler.getOrCreateData(sp);
        if (player.isShiftKeyDown()) {
            if (data.manualRefreshEnabled) {
                if (TidalManager.forceRefresh(sp, data)) {
                    NetworkHandler.savePlayerData(sp, data);
                    PacketDistributor.sendToPlayer(sp, new com.trs.network.CloseScreenPayload());
                    NetworkHandler.sendForcedRefreshMessage(sp);
                }
                return InteractionResultHolder.sidedSuccess(held, false);
            }
            return InteractionResultHolder.fail(held);
        }

        return InteractionResultHolder.sidedSuccess(held, false);
    }
}
