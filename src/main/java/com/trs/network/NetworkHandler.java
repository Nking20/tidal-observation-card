package com.trs.network;

import com.mojang.logging.LogUtils;
import com.trs.config.TidalLevelsConfig;
import com.trs.config.TidalPoolsConfig;
import com.trs.config.TrsSetConfig;
import com.trs.data.CardData;
import com.trs.data.PlayerTidalData;
import com.trs.data.TidalManager;
import com.trs.network.OpenScreenPayload.CardPayload;
import com.trs.registry.ModItems;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.commands.Commands;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Central class responsible for registering custom network payloads and handling
 * their logic on both sides.
 */
public final class NetworkHandler {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Random RANDOM = new Random();
    private static final Map<UUID, PlayerTidalData> runtimeData = new HashMap<>();
    private static final ClientPayloadBridge CLIENT_PAYLOAD_BRIDGE = createClientPayloadBridge();

    private NetworkHandler() {}

    /** Registers common/server payloads on the mod event bus. */
    public static void registerPayloads(final RegisterPayloadHandlersEvent event) {
        final PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(OpenScreenPayload.TYPE, OpenScreenPayload.STREAM_CODEC, NetworkHandler::handleOpenScreen);
        registrar.playToClient(UpdateCardPayload.TYPE, UpdateCardPayload.STREAM_CODEC, NetworkHandler::handleUpdateCard);
        registrar.playToClient(CloseScreenPayload.TYPE, CloseScreenPayload.STREAM_CODEC, NetworkHandler::handleCloseScreen);
        registrar.playToServer(InteractCardPayload.TYPE, InteractCardPayload.STREAM_CODEC, NetworkHandler::handleInteract);
    }

    private static ClientPayloadBridge createClientPayloadBridge() {
        if (!FMLEnvironment.dist.isClient()) {
            return ClientPayloadBridge.NOOP;
        }
        try {
            Class<?> bridgeClass = Class.forName("com.trs.client.ClientPayloadBridgeImpl");
            return (ClientPayloadBridge) bridgeClass.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to initialize client payload bridge", e);
        }
    }

    private static void handleOpenScreen(final OpenScreenPayload payload, final IPayloadContext context) {
        context.enqueueWork(() -> {
            CLIENT_PAYLOAD_BRIDGE.openScreen(payload.cards());
        }).exceptionally(throwable -> {
            LOGGER.error("Failed to handle open screen payload", throwable);
            return null;
        });
    }

    private static void handleUpdateCard(final UpdateCardPayload payload, final IPayloadContext context) {
        context.enqueueWork(() -> {
                    CLIENT_PAYLOAD_BRIDGE.updateCard(payload.cardIndex(), payload.card());
                })
                .exceptionally(throwable -> {
                    LOGGER.error("Failed to handle update card payload", throwable);
                    return null;
                });
    }
    private static void handleCloseScreen(final CloseScreenPayload payload, final IPayloadContext context) {
        context.enqueueWork(() -> {
            CLIENT_PAYLOAD_BRIDGE.closeScreen();
        }).exceptionally(throwable -> {
            LOGGER.error("Failed to handle close screen payload", throwable);
            return null;
        });
    }

    private static void handleInteract(final InteractCardPayload payload, final IPayloadContext context) {
        Player p = context.player();
        if (!(p instanceof ServerPlayer player)) {
            return;
        }
        int index = payload.cardIndex();
        int action = payload.action();
        int level = payload.level();
        PlayerTidalData data = getOrCreateData(player);
        boolean refreshed = TidalManager.checkRefresh(player, data);
        if (refreshed) {
            savePlayerData(player, data);
            PacketDistributor.sendToPlayer(player, new CloseScreenPayload());
            if (playerHasObservationCard(player)) {
                sendDailyRefreshMessage(player);
            }
            if (action != 0) {
                return;
            }
        }
        switch (action) {
            case 0 -> handleOpenRequest(player, data);
            case 1 -> handlePreview(player, data, index, level);
            case 2 -> handleConfirmObservation(player, data, index);
            case 3 -> handlePurchase(player, data, index);
            case 4 -> handleAbandon(player, data, index);
            default -> LOGGER.warn("Ignoring unknown tidal action {} from {}", action, player.getGameProfile().getName());
        }
    }

    private static void handleOpenRequest(ServerPlayer player, PlayerTidalData data) {
        List<CardPayload> list = new ArrayList<>(12);
        for (CardData c : data.cards) {
            CompoundTag tag = itemStackToTag(c.revealedItem, player.registryAccess());
            list.add(new CardPayload(c.state.ordinal(), c.previewLevel, c.revealedLevel, tag, c.revealedCount, c.buyPrice));
        }
        PacketDistributor.sendToPlayer(player, new OpenScreenPayload(list));
    }

    private static void handlePreview(ServerPlayer player, PlayerTidalData data, int index, int level) {
        if (index < 0 || index >= data.cards.length) return;
        CardData card = data.cards[index];
        if (card.state != CardData.State.GRAY) return;
        card.previewLevel = level;
        sendCardUpdate(player, index, card);
        savePlayerData(player, data);
    }

    private static void handleConfirmObservation(ServerPlayer player, PlayerTidalData data, int index) {
        if (index < 0 || index >= data.cards.length) return;
        CardData card = data.cards[index];
        if (card.state != CardData.State.GRAY || card.previewLevel <= 0) return;

        TidalLevelsConfig.LevelConfig levelCfg;
        try {
            levelCfg = TidalLevelsConfig.getLevel(card.previewLevel);
        } catch (Exception ex) {
            player.sendSystemMessage(Component.translatable("message.trs.config_error"));
            return;
        }
        int cost = levelCfg.observeCost;
        boolean creativeBypass = player.getAbilities().instabuild && TrsSetConfig.creativeFreeObserve();
        if (!creativeBypass) {
            int available = countCurrency(player, levelCfg.observeCurrency);
            if (available < cost) {
                card.previewLevel = -1;
                sendCardUpdate(player, index, card);
                savePlayerData(player, data);
                return;
            }
            removeCurrency(player, levelCfg.observeCurrency, cost);
        }
        TidalPoolsConfig.RewardResult result = TidalPoolsConfig.rollReward(card.previewLevel, RANDOM);
        card.state = CardData.State.WHITE;
        card.revealedLevel = card.previewLevel;
        card.revealedItem = result.stack;
        card.revealedCount = result.count;
        card.buyPrice = result.price;
        card.previewLevel = -1;
        sendCardUpdate(player, index, card);
        savePlayerData(player, data);
    }

    private static void handlePurchase(ServerPlayer player, PlayerTidalData data, int index) {
        if (index < 0 || index >= data.cards.length) return;
        CardData card = data.cards[index];
        if (card.state != CardData.State.WHITE || card.revealedLevel <= 0) return;

        TidalLevelsConfig.LevelConfig lvlCfg;
        try {
            lvlCfg = TidalLevelsConfig.getLevel(card.revealedLevel);
        } catch (Exception ex) {
            player.sendSystemMessage(Component.translatable("message.trs.config_error"));
            return;
        }
        int price = card.buyPrice;
        boolean creativeBypass = player.getAbilities().instabuild && TrsSetConfig.creativeFreeRedeem();
        if (!creativeBypass) {
            int available = countCurrency(player, lvlCfg.redeemCurrency);
            if (available < price) {
                return;
            }
            removeCurrency(player, lvlCfg.redeemCurrency, price);
        }
        ItemStack reward = card.revealedItem.copy();
        reward.setCount(card.revealedCount);
        boolean added = player.getInventory().add(reward);
        if (!added) {
            player.spawnAtLocation(reward);
        }
        card.state = CardData.State.BLACK_REDEEMED;
        sendCardUpdate(player, index, card);
        savePlayerData(player, data);
    }

    private static void handleAbandon(ServerPlayer player, PlayerTidalData data, int index) {
        if (index < 0 || index >= data.cards.length) return;
        CardData card = data.cards[index];
        if (card.state != CardData.State.WHITE || card.revealedLevel <= 0) return;

        ItemStack comp = TidalPoolsConfig.rollAbandon(card.revealedLevel, RANDOM);
        if (!comp.isEmpty()) {
            boolean added = player.getInventory().add(comp.copy());
            if (!added) {
                player.spawnAtLocation(comp);
            }
        }
        card.state = CardData.State.BLACK_ABANDONED;
        sendCardUpdate(player, index, card);
        savePlayerData(player, data);
    }

    private static void sendCardUpdate(ServerPlayer player, int index, CardData card) {
        CompoundTag tag = itemStackToTag(card.revealedItem, player.registryAccess());
        CardPayload payload = new CardPayload(card.state.ordinal(), card.previewLevel, card.revealedLevel, tag, card.revealedCount, card.buyPrice);
        PacketDistributor.sendToPlayer(player, new UpdateCardPayload(index, payload));
    }


    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        PlayerTidalData data = getOrCreateData(player);
        if (TidalManager.checkRefresh(player, data)) {
            savePlayerData(player, data);
            if (playerHasObservationCard(player)) {
                sendDailyRefreshMessage(player);
            }
        }
    }

    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            runtimeData.remove(player.getUUID());
        }
    }

    public static void onServerStopping(ServerStoppingEvent event) {
        runtimeData.clear();
    }


    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("trs")
                        .then(Commands.literal("try")
                                .requires(source -> source.hasPermission(0))
                                .executes(ctx -> {
                                    var source = ctx.getSource();
                                    var entity = source.getEntity();
                                    if (!(entity instanceof ServerPlayer player)) {
                                        source.sendFailure(Component.translatable("command.trs.only_player"));
                                        return 0;
                                    }
                                    PlayerTidalData data = getOrCreateData(player);
                                    data.manualRefreshEnabled = !data.manualRefreshEnabled;
                                    savePlayerData(player, data);
                                    if (data.manualRefreshEnabled) {
                                        player.sendSystemMessage(Component.translatable("command.trs.try_on"));
                                    } else {
                                        player.sendSystemMessage(Component.translatable("command.trs.try_off"));
                                    }
                                    return 1;
                                }))
        );
    }

    public static PlayerTidalData getOrCreateData(ServerPlayer player) {
        UUID uuid = player.getUUID();
        PlayerTidalData cached = runtimeData.get(uuid);
        if (cached != null) {
            return cached;
        }
        PlayerTidalData newData;
        CompoundTag tag = player.getPersistentData().getCompound("trs_tidal");
        if (!tag.isEmpty()) {
            newData = PlayerTidalData.fromTag(tag, player.registryAccess());
        } else {
            newData = new PlayerTidalData();
        }
        runtimeData.put(uuid, newData);
        return newData;
    }

    public static void savePlayerData(ServerPlayer player, PlayerTidalData data) {
        CompoundTag tag = new CompoundTag();
        data.toTag(tag, player.registryAccess());
        player.getPersistentData().put("trs_tidal", tag);
        runtimeData.put(player.getUUID(), data);
    }

    private static int countCurrency(ServerPlayer player, ResourceLocation currency) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty() && currency.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static void removeCurrency(ServerPlayer player, ResourceLocation currency, int amount) {
        int remaining = amount;
        for (int i = 0; i < player.getInventory().items.size(); i++) {
            ItemStack stack = player.getInventory().items.get(i);
            if (!stack.isEmpty() && currency.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                int remove = Math.min(stack.getCount(), remaining);
                stack.shrink(remove);
                remaining -= remove;
                if (remaining <= 0) {
                    return;
                }
            }
        }
    }

    private static boolean shouldBroadcastTo(ServerPlayer player) {
        return TrsSetConfig.broadcastWithoutCard() || playerHasObservationCard(player);
    }

    private static void sendDailyRefreshMessage(ServerPlayer player) {
        if (TrsSetConfig.enableDailyRefreshMessage() && shouldBroadcastTo(player)) {
            player.sendSystemMessage(Component.translatable("message.trs.refresh.daily"));
        }
    }

    public static void sendForcedRefreshMessage(ServerPlayer player) {
        if (TrsSetConfig.enableForcedRefreshMessage() && shouldBroadcastTo(player)) {
            player.sendSystemMessage(Component.translatable("message.trs.refresh.manual_test"));
        }
    }

    private static boolean playerHasObservationCard(ServerPlayer player) {
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty() && stack.is(ModItems.TIDAL_OBSERVATION_CARD.get())) {
                return true;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (!stack.isEmpty() && stack.is(ModItems.TIDAL_OBSERVATION_CARD.get())) {
                return true;
            }
        }
        for (ItemStack stack : player.getInventory().armor) {
            if (!stack.isEmpty() && stack.is(ModItems.TIDAL_OBSERVATION_CARD.get())) {
                return true;
            }
        }
        return false;
    }


    private static CompoundTag itemStackToTag(ItemStack stack, HolderLookup.Provider registries) {
        if (stack == null || stack.isEmpty()) {
            return new CompoundTag();
        }
        Tag saved = stack.saveOptional(registries);
        return saved instanceof CompoundTag compound ? compound : new CompoundTag();
    }

    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.serverLevel().getGameTime() % 20L != 0L) {
            return;
        }
        PlayerTidalData data = getOrCreateData(player);
        if (TidalManager.checkRefresh(player, data)) {
            savePlayerData(player, data);
            PacketDistributor.sendToPlayer(player, new CloseScreenPayload());
            if (playerHasObservationCard(player)) {
                sendDailyRefreshMessage(player);
            }
        }
    }
}
