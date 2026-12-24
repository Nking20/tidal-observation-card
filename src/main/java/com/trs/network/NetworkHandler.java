package com.trs.network;

import com.mojang.logging.LogUtils;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.trs.api.currency.TidalCurrencyApi;
import com.trs.config.ConfigJson5;
import com.trs.config.EditableConfigFile;
import com.trs.config.TidalLevelsConfig;
import com.trs.config.TidalPoolsConfig;
import com.trs.config.TidalSpinConfig;
import com.trs.config.TrsSetConfig;
import com.trs.config.ConfigFingerprint;
import com.trs.currency.CurrencyRef;
import com.trs.data.CardData;
import com.trs.data.PlayerInventoryAccess;
import com.trs.data.PlayerTidalData;
import com.trs.data.PaymentTransaction;
import com.trs.data.RewardDelivery;
import com.trs.data.TidalPayments;
import com.trs.data.StarterCardManager;
import com.trs.data.TidalAnalytics;
import com.trs.data.TidalManager;
import com.trs.data.SpinSession;
import com.trs.item.TidalVoucherItem;
import com.trs.network.OpenScreenPayload.CardPayload;
import com.trs.registry.ModItems;
import com.trs.reward.RewardTypes;
import com.trs.reward.SpinRewardPlan;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.commands.Commands;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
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
    private static final int ACTION_BATCH_OBSERVE = 5;
    private static final int ACTION_START_SPIN = 6;
    private static final int ACTION_PRESERVE = 7;
    private static final int SPIN_MODE_SHALLOW = 1;
    private static final int SPIN_MODE_RETURNING = 2;
    private static final int SPIN_MODE_DEEP = 3;
    private static final int ORB_FULL_REFRESH = 0;
    private static final int ORB_DOUBLE = 1;
    private static final int ORB_TRIPLE = 2;
    private static final int ORB_EDGE = 3;
    private static final int ORB_MIRROR = 4;
    private static final int SPIN_ORB_SLOTS = 4;
    private static final Map<UUID, PlayerTidalData> runtimeData = new HashMap<>();
    private static final Map<UUID, CardView> cardViews = new HashMap<>();
    private static final Map<UUID, String> sentConfigVersions = new HashMap<>();
    private static final ClientPayloadBridge CLIENT_PAYLOAD_BRIDGE = createClientPayloadBridge();

    private NetworkHandler() {}

    /** Registers common/server payloads on the mod event bus. */
    public static void registerPayloads(final RegisterPayloadHandlersEvent event) {
        final PayloadRegistrar registrar = event.registrar("19");
        registrar.playToClient(ConfigPoolSaveResultPayload.TYPE, ConfigPoolSaveResultPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> CLIENT_PAYLOAD_BRIDGE.configSaveResult(payload)));
        registrar.playToClient(TrsConfigSyncPayload.TYPE, TrsConfigSyncPayload.STREAM_CODEC, NetworkHandler::handleConfigSync);
        registrar.playToClient(OpenScreenPayload.TYPE, OpenScreenPayload.STREAM_CODEC, NetworkHandler::handleOpenScreen);
        registrar.playToClient(UpdateCardPayload.TYPE, UpdateCardPayload.STREAM_CODEC, NetworkHandler::handleUpdateCard);
        registrar.playToClient(CloseScreenPayload.TYPE, CloseScreenPayload.STREAM_CODEC, NetworkHandler::handleCloseScreen);
        registrar.playToClient(TidalSpinPayload.TYPE, TidalSpinPayload.STREAM_CODEC, NetworkHandler::handleSpinUpdate);
        registrar.playToClient(OpenConfigScreenPayload.TYPE, OpenConfigScreenPayload.STREAM_CODEC, NetworkHandler::handleOpenConfigScreen);
        registrar.playToClient(OpenHistoryPayload.TYPE, OpenHistoryPayload.STREAM_CODEC, NetworkHandler::handleOpenHistory);
        registrar.playToClient(TidalActionResultPayload.TYPE, TidalActionResultPayload.STREAM_CODEC, NetworkHandler::handleActionResult);
        registrar.playToServer(InteractCardPayload.TYPE, InteractCardPayload.STREAM_CODEC, NetworkHandler::handleInteract);
        registrar.playToServer(TidalSpinActionPayload.TYPE, TidalSpinActionPayload.STREAM_CODEC, NetworkHandler::handleSpinAction);
        registrar.playToServer(ConfigEditorActionPayload.TYPE, ConfigEditorActionPayload.STREAM_CODEC, NetworkHandler::handleConfigEditorAction);
        registrar.playToServer(SaveConfigPoolPayload.TYPE, SaveConfigPoolPayload.STREAM_CODEC, NetworkHandler::handleSaveConfigPool);
        registrar.playToServer(ConfigFilePayloads.Request.TYPE, ConfigFilePayloads.Request.CODEC, NetworkHandler::handleConfigFile);
        registrar.playToClient(ConfigFilePayloads.Result.TYPE, ConfigFilePayloads.Result.CODEC,
                (payload, context) -> context.enqueueWork(() -> CLIENT_PAYLOAD_BRIDGE.configFileResult(payload)));
        registrar.playToServer(HistoryActionPayload.TYPE, HistoryActionPayload.STREAM_CODEC, NetworkHandler::handleHistoryAction);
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
            CLIENT_PAYLOAD_BRIDGE.openScreen(payload.cards(), payload.tideValue(), payload.preserveRemaining(),
                    payload.freeObserveUses(), payload.observeDiscountUses(), payload.observeDiscountPercent(), payload.viewToken());
        }).exceptionally(throwable -> {
            LOGGER.error("Failed to handle open screen payload", throwable);
            return null;
        });
    }

    private static void handleConfigSync(final TrsConfigSyncPayload payload, final IPayloadContext context) {
        context.enqueueWork(() -> {
            CLIENT_PAYLOAD_BRIDGE.applyConfig(payload);
        }).exceptionally(throwable -> {
            LOGGER.error("Failed to handle config sync payload", throwable);
            return null;
        });
    }

    private static void handleUpdateCard(final UpdateCardPayload payload, final IPayloadContext context) {
        context.enqueueWork(() -> {
                    CLIENT_PAYLOAD_BRIDGE.updateCard(payload.cardIndex(), payload.card(), payload.tideValue(), payload.preserveRemaining(),
                            payload.freeObserveUses(), payload.observeDiscountUses(), payload.observeDiscountPercent());
                })
                .exceptionally(throwable -> {
                    LOGGER.error("Failed to handle update card payload", throwable);
                    return null;
                });
    }

    private static void handleSpinUpdate(final TidalSpinPayload payload, final IPayloadContext context) {
        context.enqueueWork(() -> CLIENT_PAYLOAD_BRIDGE.updateSpin(payload)).exceptionally(throwable -> {
            LOGGER.error("Failed to handle tidal spin payload", throwable);
            return null;
        });
    }

    private static void handleOpenConfigScreen(final OpenConfigScreenPayload payload, final IPayloadContext context) {
        context.enqueueWork(() -> CLIENT_PAYLOAD_BRIDGE.openConfigEditor(payload)).exceptionally(throwable -> {
            LOGGER.error("Failed to handle config editor payload", throwable);
            return null;
        });
    }

    private static void handleOpenHistory(final OpenHistoryPayload payload, final IPayloadContext context) {
        context.enqueueWork(() -> CLIENT_PAYLOAD_BRIDGE.openHistory(payload)).exceptionally(throwable -> {
            LOGGER.error("Failed to handle history payload", throwable);
            return null;
        });
    }

    private static void handleActionResult(final TidalActionResultPayload payload, final IPayloadContext context) {
        context.enqueueWork(() -> CLIENT_PAYLOAD_BRIDGE.showActionResult(payload)).exceptionally(throwable -> {
            LOGGER.error("Failed to handle tidal action result payload", throwable);
            return null;
        });
    }

    private static void handleHistoryAction(final HistoryActionPayload payload, final IPayloadContext context) {
        Player p = context.player();
        if (!(p instanceof ServerPlayer player) || payload.action() != HistoryActionPayload.OPEN) return;
        context.enqueueWork(() -> { if (isConnected(player)) openHistory(player); }).exceptionally(throwable -> {
            LOGGER.error("Failed to open recent history", throwable);
            return null;
        });
    }

    private static void handleSpinAction(final TidalSpinActionPayload payload, final IPayloadContext context) {
        Player p = context.player();
        if (!(p instanceof ServerPlayer player)) {
            return;
        }
        context.enqueueWork(() -> {
            if (!isConnected(player)) return;
            try {
                handleSpinActionRequest(player, payload);
            } finally {
                PacketDistributor.sendToPlayer(player, new TidalActionResultPayload(payload.cardIndex(), TidalActionResultPayload.ACTION_COMPLETE));
            }
        }).exceptionally(throwable -> {
            LOGGER.error("Failed to handle tidal spin action", throwable);
            return null;
        });
    }

    private static void handleConfigEditorAction(final ConfigEditorActionPayload payload, final IPayloadContext context) {
        Player p = context.player();
        if (!(p instanceof ServerPlayer player) || !player.hasPermissions(2)) {
            return;
        }
        context.enqueueWork(() -> {
            if (isConnected(player) && player.hasPermissions(2)) handleConfigEditorActionRequest(player, payload);
        }).exceptionally(throwable -> {
            LOGGER.error("Failed to handle config editor action", throwable);
            return null;
        });
    }

    private static void handleConfigFile(ConfigFilePayloads.Request payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !player.hasPermissions(2)) return;
        EditableConfigFile file = EditableConfigFile.byId(payload.file());
        if (file == null || payload.requestId() <= 0) return;
        context.enqueueWork(() -> {
            if (!isConnected(player) || !player.hasPermissions(2)) return;
            Path directory = FMLPaths.CONFIGDIR.get().resolve("trs");
            try {
                boolean saving = !payload.revision().isEmpty();
                var snapshot = saving
                        ? file.save(directory, payload.revision(), payload.text(), player.registryAccess())
                        : file.read(directory);
                if (snapshot == null) {
                    sendConfigFileError(player, payload, "screen.trs.config.conflict");
                } else if (snapshot.text().length() > EditableConfigFile.MAX_TEXT) {
                    sendConfigFileError(player, payload, "screen.trs.config.files.too_large");
                } else {
                    if (saving) syncReloadedConfig(player.server);
                    PacketDistributor.sendToPlayer(player, new ConfigFilePayloads.Result(payload.file(), payload.requestId(),
                            snapshot.fileName(), snapshot.revision(), snapshot.text(), ""));
                }
            } catch (Exception invalid) {
                LOGGER.warn("Could not edit TRS configuration {}", file, invalid);
                String message = invalid.getMessage();
                if (message == null || invalid instanceof java.io.IOException) message = "screen.trs.config.files.failed";
                sendConfigFileError(player, payload, message.substring(0, Math.min(message.length(), 512)));
            }
        });
    }

    private static void sendConfigFileError(ServerPlayer player, ConfigFilePayloads.Request request, String error) {
        PacketDistributor.sendToPlayer(player,
                new ConfigFilePayloads.Result(request.file(), request.requestId(), "", "", "", error));
    }

    private static void handleSaveConfigPool(final SaveConfigPoolPayload payload, final IPayloadContext context) {
        Player p = context.player();
        if (!(p instanceof ServerPlayer player)) return;
        context.enqueueWork(() -> {
            if (!isConnected(player)) return;
            if (!player.hasPermissions(2)) {
                sendSaveFailure(player, payload.requestId(), "screen.trs.config.permission_denied");
                return;
            }
            handleSaveConfigPoolRequest(player, payload);
        }).exceptionally(throwable -> {
            LOGGER.error("Failed to save config editor pool", throwable);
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
        if (!(context.player() instanceof ServerPlayer player) || !isConnected(player)) return;
        try {
            handleInteractRequest(player, payload);
        } finally {
            if (isConnected(player)) {
                PacketDistributor.sendToPlayer(player, new TidalActionResultPayload(payload.cardIndex(), TidalActionResultPayload.ACTION_COMPLETE));
            }
        }
    }

    private record CardView(long token, long lastRequest) {
        boolean accepts(InteractCardPayload payload) {
            return token == payload.viewToken() && payload.requestId() > lastRequest;
        }
    }

    private static boolean isConnected(ServerPlayer player) {
        return player.connection != null && player.connection.isAcceptingMessages()
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private static void handleInteractRequest(ServerPlayer player, InteractCardPayload payload) {
        int index = payload.cardIndex();
        int action = payload.action();
        int level = payload.level();
        if (!payload.validFor(TrsSetConfig.getTotalCardCount(), TrsSetConfig.getCardsPerPage())) return;
        if (action != 0) {
            CardView view = cardViews.get(player.getUUID());
            if (view == null || !view.accepts(payload)) return;
            cardViews.put(player.getUUID(), new CardView(view.token(), payload.requestId()));
        }
        PlayerTidalData data = getOrCreateData(player);
        boolean activeBeforeRefresh = data.activeThisCycle;
        boolean refreshed = TidalManager.checkRefresh(player, data);
        if (refreshed) {
            savePlayerData(player, data);
            invalidateCardView(player);
            if (shouldNotifyDailyRefresh(player, activeBeforeRefresh)) {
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
            case ACTION_BATCH_OBSERVE -> handleBatchObservation(player, data, index, level);
            case ACTION_START_SPIN -> handleStartSpin(player, data, level);
            case ACTION_PRESERVE -> handlePreserve(player, data, index);
            default -> { }
        }
    }

    private static void handleOpenRequest(ServerPlayer player, PlayerTidalData data) {
        if (RewardDelivery.retryPending(player, data)) checkpointPlayerData(player, data);
        data.ensureCardCount(TrsSetConfig.getTotalCardCount());
        int accessible = data.accessibleCardCount(TrsSetConfig.getTotalCardCount());
        List<CardPayload> list = new ArrayList<>(accessible);
        for (int i = 0; i < accessible; i++) {
            CardData c = data.cards[i];
            CompoundTag tag = itemStackToTag(c.revealedItem, player.registryAccess());
            list.add(new CardPayload(c.state.ordinal(), c.previewLevel, c.revealedLevel, tag,
                    c.rewardType, c.rewardTarget, c.rewardDuration, c.rewardAmplifier, c.rewardValue,
                    c.revealedCount, c.buyPrice, c.spinResult, c.randomLevel, c.preserved, encodedRedeemCurrency(c)));
        }
        sendConfigSync(player);
        long viewToken = java.util.concurrent.ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        cardViews.put(player.getUUID(), new CardView(viewToken, 0));
        PacketDistributor.sendToPlayer(player, new OpenScreenPayload(list, data.tideValue, preserveRemaining(data),
                data.freeObserveUses, data.observeDiscountUses, data.observeDiscountPercent, viewToken));
        if (data.spinSession != null) {
            data.spinSession.cardIndex = SpinSession.newToken();
            sendSpinUpdate(player, data.spinSession);
        }
    }

    private static void handlePreview(ServerPlayer player, PlayerTidalData data, int index, int level) {
        if (!data.isAccessibleCard(index, TrsSetConfig.getTotalCardCount())) return;
        CardData card = data.cards[index];
        if (card.state != CardData.State.GRAY) return;
        if (level <= 0) {
            card.previewLevel = -1;
            sendCardUpdate(player, index, card);
            savePlayerData(player, data);
            return;
        }
        if (TrsSetConfig.isRandomSingleObserveMode()) {
            level = card.randomLevel;
        }
        if (TrsSetConfig.isBlindLevelObserveMode()) {
            level = TrsSetConfig.getBlindLevelCostLevel();
        }
        if (!TrsSetConfig.isRandomSingleObserveMode() && !TrsSetConfig.isBlindLevelObserveMode() && level > 0 && !TrsSetConfig.isVisibleLevel(level)) return;
        card.previewLevel = level;
        sendCardUpdate(player, index, card);
        savePlayerData(player, data);
    }

    private static void handleConfirmObservation(ServerPlayer player, PlayerTidalData data, int index) {
        if (!data.isAccessibleCard(index, TrsSetConfig.getTotalCardCount())) return;
        CardData card = data.cards[index];
        if (card.state != CardData.State.GRAY || card.previewLevel < 1 || card.previewLevel > 5) return;
        int expectedLevel = TrsSetConfig.isBlindLevelObserveMode() ? TrsSetConfig.getBlindLevelCostLevel()
                : TrsSetConfig.isRandomSingleObserveMode() ? card.randomLevel : card.previewLevel;
        if (card.previewLevel != expectedLevel
                || (!TrsSetConfig.isRandomSingleObserveMode() && !TrsSetConfig.isBlindLevelObserveMode()
                && !TrsSetConfig.isVisibleLevel(expectedLevel))) {
            card.previewLevel = -1;
            savePlayerData(player, data);
            sendCardUpdate(player, index, card);
            return;
        }

        TidalLevelsConfig.LevelConfig levelCfg;
        try {
            levelCfg = TidalLevelsConfig.getLevel(card.previewLevel);
        } catch (Exception ex) {
            player.sendSystemMessage(Component.translatable("message.trs.config_error"));
            return;
        }
        int cost = levelCfg.observeCost;
        int actualLevel = TrsSetConfig.isBlindLevelObserveMode() ? TrsSetConfig.pickBlindLevel(RANDOM) : card.previewLevel;
        PreparedObservation prepared = prepareObservation(player, index, actualLevel);
        if (prepared == null) return;
        boolean creativeBypass = player.getAbilities().instabuild && TrsSetConfig.creativeFreeObserve();
        if (!consumeObserveRequirement(player, data, card.previewLevel, levelCfg.observeCurrency, cost, creativeBypass)) {
            card.previewLevel = -1;
            sendCardUpdate(player, index, card);
            savePlayerData(player, data);
            return;
        }
        assignReward(card, prepared);
        data.activeThisCycle = true;
        addTideValue(data, actualLevel, "observe");
        checkpointPlayerData(player, data);
        TidalAnalytics.recordObserve(player, index, actualLevel, card.revealedItem, card.revealedCount, card.buyPrice);
        sendCardUpdate(player, index, card);
    }

    private static void handleBatchObservation(ServerPlayer player, PlayerTidalData data, int pageStart, int level) {
        if (!TrsSetConfig.isRandomSingleObserveMode() && !TrsSetConfig.isBlindLevelObserveMode() && !TrsSetConfig.isVisibleLevel(level)) {
            player.sendSystemMessage(Component.translatable("message.trs.batch_invalid_level"));
            return;
        }
        int cardsPerPage = TrsSetConfig.getCardsPerPage();
        int start = pageStart;
        int end = Math.min(data.accessibleCardCount(TrsSetConfig.getTotalCardCount()), start + cardsPerPage);
        List<Integer> targets = new ArrayList<>();
        for (int i = start; i < end; i++) {
            if (data.cards[i].state == CardData.State.GRAY) {
                targets.add(i);
            }
        }
        if (targets.isEmpty()) {
            player.sendSystemMessage(Component.translatable("message.trs.batch_no_cards"));
            return;
        }

        boolean creativeBypass = player.getAbilities().instabuild && TrsSetConfig.creativeFreeObserve();

        List<PreparedObservation> completed = new ArrayList<>();
        boolean paymentFailed = false;
        try {
            for (int index : targets) {
                CardData card = data.cards[index];
                int costLevel = TrsSetConfig.isBlindLevelObserveMode() ? TrsSetConfig.getBlindLevelCostLevel()
                        : TrsSetConfig.isRandomSingleObserveMode() ? card.randomLevel : level;
                if (costLevel < 1 || costLevel > 5) break;
                int actualLevel = TrsSetConfig.isBlindLevelObserveMode() ? TrsSetConfig.pickBlindLevel(RANDOM) : costLevel;
                PreparedObservation observation = prepareObservation(player, index, actualLevel);
                if (observation == null) break;
                TidalLevelsConfig.LevelConfig costConfig = TidalLevelsConfig.getLevel(costLevel);
                // Commit the affordable prefix, even when a later card or provider fails.
                if (!creativeBypass && !consumeVoucher(player, TidalVoucherItem.VoucherType.OBSERVE, costLevel)
                        && !tryConsumeCurrency(player, costConfig.observeCurrency, costConfig.observeCost)) {
                    paymentFailed = true;
                    break;
                }
                assignReward(card, observation);
                data.activeThisCycle = true;
                addTideValue(data, actualLevel, "observe");
                completed.add(observation);
            }
        } finally {
            if (!completed.isEmpty()) checkpointPlayerData(player, data);
        }
        for (PreparedObservation observation : completed) {
            CardData card = data.cards[observation.index()];
            TidalAnalytics.recordObserve(player, observation.index(), observation.level(),
                    card.revealedItem, card.revealedCount, card.buyPrice);
            sendCardUpdate(player, observation.index(), card);
        }
        if (paymentFailed) {
            player.sendSystemMessage(Component.translatable("message.trs.batch_payment_failed", completed.size()));
        }
    }

    private static void handlePurchase(ServerPlayer player, PlayerTidalData data, int index) {
        if (!data.isAccessibleCard(index, TrsSetConfig.getTotalCardCount())) return;
        CardData card = data.cards[index];
        if (card.state != CardData.State.WHITE || card.revealedLevel < 1 || card.revealedLevel > 5) return;

        CurrencyRef redeemCurrency = card.redeemCurrency != null ? card.redeemCurrency
                : TidalLevelsConfig.getLevel(card.revealedLevel).redeemCurrency;
        int price = card.buyPrice;
        if (!canGrantReward(card, player)) {
            player.sendSystemMessage(Component.translatable("message.trs.reward_unavailable"));
            return;
        }
        List<PreparedObservation> extraReveals = prepareExtraReveals(player, data, index, card);
        if (extraReveals == null) return;
        boolean creativeBypass = player.getAbilities().instabuild && TrsSetConfig.creativeFreeRedeem();
        PaymentTransaction payment = TidalPayments.redeem(player, data, card.revealedLevel,
                redeemCurrency, price, creativeBypass,
                RewardTypes.CURRENCY.equals(card.rewardType) || RewardTypes.EFFECT.equals(card.rewardType)
                        || RewardTypes.EXPERIENCE.equals(card.rewardType));
        if (payment == null) {
            PacketDistributor.sendToPlayer(player,
                    new TidalActionResultPayload(index, TidalActionResultPayload.REDEEM_NOT_ENOUGH));
            return;
        }
        try (payment) {
            if (!grantReward(player, data, card, extraReveals)) {
                player.sendSystemMessage(Component.translatable("message.trs.reward_unavailable"));
                payment.close();
                checkpointPlayerData(player, data);
                return;
            }
            payment.commit();
        }
        ItemStack reward = card.revealedItem.copy();
        reward.setCount(card.revealedCount);
        card.state = CardData.State.BLACK_REDEEMED;
        card.preserved = false;
        data.activeThisCycle = true;
        data.addRecentResult(new PlayerTidalData.RecentResult(PlayerTidalData.HISTORY_REDEEM,
                System.currentTimeMillis(), card.revealedLevel, reward, ItemStack.EMPTY, price, 0, card.rewardType),
                TrsSetConfig.getHistoryLimit());
        addTideValue(data, card.revealedLevel, "redeem");
        checkpointPlayerData(player, data);
        TidalAnalytics.recordRedeem(player, index, card.revealedLevel, reward, reward.getCount(), price);
        for (PreparedObservation extra : extraReveals) {
            CardData revealed = data.cards[extra.index()];
            TidalAnalytics.recordObserve(player, extra.index(), extra.level(), revealed.revealedItem,
                    revealed.revealedCount, revealed.buyPrice);
            sendCardUpdate(player, extra.index(), revealed);
        }
        sendCardUpdate(player, index, card);
    }

    private static void handleAbandon(ServerPlayer player, PlayerTidalData data, int index) {
        if (!data.isAccessibleCard(index, TrsSetConfig.getTotalCardCount())) return;
        CardData card = data.cards[index];
        if (card.state != CardData.State.WHITE || card.revealedLevel <= 0) return;

        ItemStack abandoned = card.revealedItem.copy();
        abandoned.setCount(card.revealedCount);
        ItemStack comp = TidalPoolsConfig.rollAbandon(card.revealedLevel, RANDOM, player.registryAccess());
        RewardDelivery.giveOrDrop(player, comp);
        card.state = CardData.State.BLACK_ABANDONED;
        card.preserved = false;
        data.activeThisCycle = true;
        data.addRecentResult(new PlayerTidalData.RecentResult(PlayerTidalData.HISTORY_ABANDON,
                System.currentTimeMillis(), card.revealedLevel, abandoned, comp, 0, 0, card.rewardType),
                TrsSetConfig.getHistoryLimit());
        addTideValue(data, card.revealedLevel, "abandon");
        checkpointPlayerData(player, data);
        TidalAnalytics.recordAbandon(player, index, card.revealedLevel, comp, comp.getCount());
        sendCardUpdate(player, index, card);
    }

    private static void handlePreserve(ServerPlayer player, PlayerTidalData data, int index) {
        if (!data.isAccessibleCard(index, TrsSetConfig.getTotalCardCount())) return;
        CardData card = data.cards[index];
        if (card.state != CardData.State.WHITE || card.revealedLevel <= 0 || card.preserved) return;
        if (preserveRemaining(data) <= 0) {
            player.sendSystemMessage(Component.translatable("message.trs.preserve_no_uses"));
            return;
        }
        int cost = TrsSetConfig.getPreserveCost(card.revealedLevel);
        boolean creativeBypass = player.getAbilities().instabuild;
        if (!creativeBypass && data.tideValue < cost) {
            player.sendSystemMessage(Component.translatable("message.trs.preserve_not_enough_tide", cost));
            return;
        }
        if (!creativeBypass) {
            data.tideValue -= cost;
        }
        data.preserveUses = saturatingAdd(data.preserveUses, 1);
        card.preserved = true;
        data.activeThisCycle = true;
        sendCardUpdate(player, index, card);
        savePlayerData(player, data);
    }

    private static void handleStartSpin(ServerPlayer player, PlayerTidalData data, int mode) {
        if (data.spinSession != null) {
            sendSpinUpdate(player, data.spinSession);
            return;
        }
        if (!TidalSpinConfig.enabled() || mode < 1 || mode > 3) return;
        if (!TidalSpinConfig.canStartMode(mode, data.tideValue)) {
            player.sendSystemMessage(Component.translatable("message.trs.spin_not_enough_progress"));
            return;
        }
        boolean bypass = player.getAbilities().instabuild && TidalSpinConfig.creativeFreeEntry();
        int paid = bypass ? 0 : TidalSpinConfig.modeCost(mode);
        SpinSession session = createSpinSession(player, mode, paid);
        data.tideValue -= paid;
        data.spinSession = session;
        data.activeThisCycle = true;
        checkpointPlayerData(player, data);
        sendSpinUpdate(player, session);
    }

    private static void handleSpinActionRequest(ServerPlayer player, TidalSpinActionPayload payload) {
        if (!payload.validArguments()) return;
        PlayerTidalData data = getOrCreateData(player);
        SpinSession session = data.spinSession;
        if (session == null || session.cardIndex != payload.cardIndex()) return;
        switch (payload.action()) {
            case TidalSpinActionPayload.ACTION_LOCK -> tryToggleSpinLock(player, session, payload.arg());
            case TidalSpinActionPayload.ACTION_ORB -> tryUseOrb(player, session, payload.arg(), -1);
            case TidalSpinActionPayload.ACTION_MIRROR -> {
                int mirrorSlot = payload.arg() / 10;
                int targetSlot = payload.arg() % 10;
                if (session.orbs[mirrorSlot] != ORB_MIRROR) return;
                tryUseOrb(player, session, mirrorSlot, targetSlot);
            }
            case TidalSpinActionPayload.ACTION_SETTLE -> settleSpinSession(player, session);
            default -> { return; }
        }
        if (data.spinSession == session) {
            session.cardIndex = SpinSession.newToken();
            checkpointPlayerData(player, data);
            sendSpinUpdate(player, session);
        }
    }

    private static void tryToggleSpinLock(ServerPlayer player, SpinSession session, int slot) {
        if (slot < 0 || slot >= session.symbols.length) return;
        if (session.locked[slot]) {
            session.locked[slot] = false;
            return;
        }
        int cost = lockCost(session);
        boolean creativeCostBypass = player.getAbilities().instabuild && TidalSpinConfig.creativeFreeCosts();
        if (!creativeCostBypass && session.points < cost) return;
        if (!creativeCostBypass) {
            session.points -= cost;
        }
        session.locked[slot] = true;
        session.lockActions = saturatingAdd(session.lockActions, 1);
    }

    private static void tryUseOrb(ServerPlayer player, SpinSession session, int orbSlot, int mirrorTargetSlot) {
        if (orbSlot < 0 || orbSlot >= session.orbs.length) return;
        int op = session.orbs[orbSlot];
        if (op == ORB_MIRROR) {
            if (mirrorTargetSlot < 0 || mirrorTargetSlot >= session.orbs.length || mirrorTargetSlot == orbSlot) return;
            int copied = session.orbs[mirrorTargetSlot];
            if (copied == ORB_MIRROR) return;
            int copiedRange = session.orbRanges[mirrorTargetSlot];
            int cost = orbCost(session, copied);
            boolean creativeCostBypass = player.getAbilities().instabuild && TidalSpinConfig.creativeFreeCosts();
            if ((!creativeCostBypass && session.points < cost) || !canApplyOrb(session, copied, copiedRange)) return;
            if (!creativeCostBypass) {
                session.points -= cost;
            }
            applyOrb(session, copied, copiedRange);
            rollOrb(session, orbSlot);
            return;
        }
        int cost = orbCost(session, op);
        boolean creativeCostBypass = player.getAbilities().instabuild && TidalSpinConfig.creativeFreeCosts();
        if ((!creativeCostBypass && session.points < cost) || !canApplyOrb(session, op, session.orbRanges[orbSlot])) return;
        if (!creativeCostBypass) {
            session.points -= cost;
        }
        applyOrb(session, op, session.orbRanges[orbSlot]);
        rollOrb(session, orbSlot);
    }

    private static boolean canApplyOrb(SpinSession session, int op, int rangeId) {
        return switch (op) {
            case ORB_FULL_REFRESH -> true;
            case ORB_DOUBLE -> hasUnlockedInRange(session, spinRange(op, rangeId));
            case ORB_TRIPLE -> hasUnlockedInRange(session, spinRange(op, rangeId));
            case ORB_EDGE -> hasUnlockedInRange(session, spinRange(op, rangeId));
            case ORB_MIRROR -> false;
            default -> false;
        };
    }

    private static boolean hasUnlockedInRange(SpinSession session, int[] range) {
        for (int slot : range) {
            if (slot >= 0 && slot < session.locked.length && !session.locked[slot]) {
                return true;
            }
        }
        return false;
    }

    private static void applyOrb(SpinSession session, int op, int rangeId) {
        clearRollingSlots(session);
        switch (op) {
            case ORB_FULL_REFRESH -> {
                for (int i = 0; i < session.symbols.length; i++) {
                    if (!session.locked[i]) {
                        session.symbols[i] = randomSymbol(session.symbolCount);
                        session.rollingSlots[i] = true;
                    }
                }
                session.fullRefreshUses = saturatingAdd(session.fullRefreshUses, 1);
            }
            case ORB_DOUBLE -> {
                refreshRange(session, spinRange(op, rangeId));
                session.doubleUses = saturatingAdd(session.doubleUses, 1);
            }
            case ORB_TRIPLE -> {
                refreshRange(session, spinRange(op, rangeId));
                session.tripleUses = saturatingAdd(session.tripleUses, 1);
            }
            case ORB_EDGE -> {
                refreshRange(session, spinRange(op, rangeId));
                session.edgeUses = saturatingAdd(session.edgeUses, 1);
            }
            default -> {
            }
        }
    }

    private static void refreshRange(SpinSession session, int[] range) {
        for (int slot : range) {
            if (slot >= 0 && slot < session.symbols.length && !session.locked[slot]) {
                session.symbols[slot] = randomSymbol(session.symbolCount);
                session.rollingSlots[slot] = true;
            }
        }
    }

    private static void clearRollingSlots(SpinSession session) {
        for (int i = 0; i < session.rollingSlots.length; i++) {
            session.rollingSlots[i] = false;
        }
    }

    private static void settleSpinSession(ServerPlayer player, SpinSession session) {
        PlayerTidalData data = getOrCreateData(player);
        if (data.spinSession != session) return;
        int hand = evaluateSpinHand(session);
        ItemStack reward = spinRewardStack(session, hand);
        data.queueItems(reward);
        data.spinSession = null;
        data.addRecentResult(new PlayerTidalData.RecentResult(PlayerTidalData.HISTORY_SPIN,
                System.currentTimeMillis(), session.rewardPlan.reward(hand).level(), reward, ItemStack.EMPTY,
                session.spinMode, hand), TrsSetConfig.getHistoryLimit());
        checkpointPlayerData(player, data);
        if (RewardDelivery.retryPending(player, data)) checkpointPlayerData(player, data);
        TidalAnalytics.recordSpin(player, -1, session.rewardPlan.reward(hand).level(), reward, reward.getCount(), hand);
    }

    private static ItemStack spinRewardStack(SpinSession session, int hand) {
        SpinRewardPlan.Reward reward = session.rewardPlan.reward(hand);
        if (reward.amount() <= 0) {
            return ItemStack.EMPTY;
        }
        ItemLike item = reward.redeem() ? ModItems.getRedeemVoucher(reward.level()) : ModItems.getObserveVoucher(reward.level());
        return new ItemStack(item.asItem(), reward.amount());
    }

    private static int evaluateSpinHand(SpinSession session) {
        int[] counts = new int[session.symbolCount];
        for (int symbol : session.symbols) {
            if (symbol >= 0 && symbol < counts.length) {
                counts[symbol]++;
            }
        }
        int pairs = 0;
        boolean three = false;
        for (int count : counts) {
            if (count == 5) return 6;
            if (count == 4) return 5;
            if (count == 3) three = true;
            if (count == 2) pairs++;
        }
        if (three && pairs == 1) return 4;
        if (three) return 3;
        if (pairs == 2) return 2;
        if (pairs == 1) return 1;
        return 0;
    }

    private static int lockCost(SpinSession session) {
        return TidalSpinConfig.lockCost(countLocked(session), session.lockActions, session.moonPhase);
    }

    private static int countLocked(SpinSession session) {
        int locked = 0;
        for (boolean value : session.locked) {
            if (value) locked++;
        }
        return locked;
    }

    private static int orbCost(SpinSession session, int op) {
        return TidalSpinConfig.orbCost(op, session.fullRefreshUses, session.doubleUses, session.tripleUses, session.edgeUses, session.moonPhase);
    }

    private static void sendSpinUpdate(ServerPlayer player, SpinSession session) {
        int[] costs = new int[session.orbs.length];
        int[] displayRanges = new int[session.orbs.length];
        for (int i = 0; i < costs.length; i++) {
            costs[i] = session.orbs[i] == ORB_MIRROR ? 0 : orbCost(session, session.orbs[i]);
            displayRanges[i] = session.orbRangeVisible[i] ? session.orbRanges[i] : -1;
        }
        int hand = evaluateSpinHand(session);
        ItemStack reward = spinRewardStack(session, hand);
        ResourceLocation rewardId = reward.isEmpty() ? ResourceLocation.fromNamespaceAndPath("minecraft", "air")
                : BuiltInRegistries.ITEM.getKey(reward.getItem());
        PacketDistributor.sendToPlayer(player, new TidalSpinPayload(session.cardIndex, session.spinMode, getOrCreateData(player).tideValue, session.points, session.moonPhase,
                session.symbols.clone(), session.locked.clone(), session.rollingSlots.clone(), session.orbs.clone(), displayRanges, costs,
                session.lockActions, hand, rewardId, reward.getCount()));
        clearRollingSlots(session);
    }

    private static int randomSymbol(int symbolCount) {
        return RANDOM.nextInt(Math.max(3, symbolCount));
    }

    private static int randomOrb() {
        int roll = RANDOM.nextInt(100);
        if (roll < 27) return ORB_FULL_REFRESH;
        if (roll < 55) return ORB_DOUBLE;
        if (roll < 78) return ORB_TRIPLE;
        if (roll < 90) return ORB_EDGE;
        return ORB_MIRROR;
    }

    private static void rollOrb(SpinSession session, int slot) {
        int op = randomOrb();
        session.orbs[slot] = op;
        session.orbRanges[slot] = randomOrbRange(op);
        session.orbRangeVisible[slot] = op == ORB_FULL_REFRESH || op == ORB_MIRROR
                || RANDOM.nextInt(100) < TidalSpinConfig.orbRangeHintChance();
    }

    private static int randomOrbRange(int op) {
        return switch (op) {
            case ORB_DOUBLE -> RANDOM.nextInt(4);
            case ORB_TRIPLE -> RANDOM.nextInt(3);
            case ORB_EDGE -> RANDOM.nextInt(2);
            default -> 0;
        };
    }

    private static int[] spinRange(int op, int rangeId) {
        return switch (op) {
            case ORB_DOUBLE -> {
                int start = Math.max(0, Math.min(3, rangeId));
                yield new int[]{start, start + 1};
            }
            case ORB_TRIPLE -> {
                int start = Math.max(0, Math.min(2, rangeId));
                yield new int[]{start, start + 1, start + 2};
            }
            case ORB_EDGE -> rangeId == 0 ? new int[]{0, 1} : new int[]{3, 4};
            default -> new int[0];
        };
    }

    private static int currentMoonPhase(ServerPlayer player) {
        long day = Math.floorDiv(player.serverLevel().getDayTime(), 24000L);
        return (int) Math.floorMod(day, 8L);
    }

    private static SpinSession createSpinSession(ServerPlayer player, int mode, int paid) {
        int moon = currentMoonPhase(player);
        List<Integer> levels = new ArrayList<>(7);
        for (int hand = 0; hand < 7; hand++) levels.add(TidalSpinConfig.rewardLevel(mode, hand));
        SpinSession session = new SpinSession(mode, moon, TidalSpinConfig.symbolCount(mode),
                TidalSpinConfig.startingPoints(mode, moon), paid, new SpinRewardPlan(levels, RANDOM));
        for (int i = 0; i < session.symbols.length; i++) session.symbols[i] = randomSymbol(session.symbolCount);
        for (int i = 0; i < session.orbs.length; i++) rollOrb(session, i);
        return session;
    }

    private static void addTideValue(PlayerTidalData data, int level, String action) {
        int gain = TidalSpinConfig.gainForAction(action, level);
        if (gain <= 0 || level <= 0) {
            return;
        }
        int cap = TidalSpinConfig.stageCapForLevel(level);
        if (data.tideValue >= cap) {
            return;
        }
        data.tideValue = Math.max(0, Math.min(cap, data.tideValue + gain));
    }

    private record PreparedObservation(int index, int level, TidalPoolsConfig.RewardResult reward, CurrencyRef redeemCurrency) {}

    private static PreparedObservation prepareObservation(ServerPlayer player, int index, int level) {
        try {
            return new PreparedObservation(index, level, TidalPoolsConfig.rollReward(level, RANDOM, player.registryAccess()),
                    TidalLevelsConfig.getLevel(level).redeemCurrency);
        } catch (RuntimeException ex) {
            LOGGER.error("Cannot prepare TRS reward for level {}", level, ex);
            player.sendSystemMessage(Component.translatable("message.trs.config_error"));
            return null;
        }
    }

    private static List<PreparedObservation> prepareExtraReveals(ServerPlayer player, PlayerTidalData data,
                                                                 int sourceIndex, CardData card) {
        if (!RewardTypes.MODIFIER.equals(card.rewardType) || !RewardTypes.EXTRA_REVEAL.equals(card.rewardTarget)) {
            return List.of();
        }
        List<Integer> candidates = new ArrayList<>();
        for (int i = 0; i < data.accessibleCardCount(TrsSetConfig.getTotalCardCount()); i++) {
            if (i != sourceIndex && data.cards[i].state == CardData.State.GRAY) candidates.add(i);
        }
        List<PreparedObservation> prepared = new ArrayList<>();
        int count = Math.min(Math.max(0, card.revealedCount), candidates.size());
        for (int i = 0; i < count; i++) {
            int index = candidates.remove(RANDOM.nextInt(candidates.size()));
            PreparedObservation observation = prepareObservation(player, index, card.revealedLevel);
            if (observation == null) return null;
            prepared.add(observation);
        }
        return prepared;
    }

    private static void assignReward(CardData card, PreparedObservation observation) {
        var result = observation.reward();
        card.state = CardData.State.WHITE;
        card.revealedLevel = observation.level();
        card.redeemCurrency = observation.redeemCurrency();
        card.revealedItem = result.stack.copy();
        card.rewardType = result.rewardType;
        card.rewardTarget = result.target;
        card.rewardDuration = RewardTypes.EFFECT.equals(result.rewardType) ? Math.max(20, result.count * 20) : 0;
        card.rewardAmplifier = result.amplifier;
        card.rewardValue = result.value;
        card.revealedCount = result.count;
        card.buyPrice = result.price;
        card.previewLevel = -1;
    }

    private static boolean canGrantReward(CardData card, ServerPlayer player) {
        if (card.revealedCount <= 0 || card.revealedCount > TidalPoolsConfig.MAX_COUNT
                || card.buyPrice <= 0 || card.buyPrice > TidalPoolsConfig.MAX_PRICE
                || !RewardTypes.EDITOR_TYPES.contains(card.rewardType)) return false;
        return switch (RewardTypes.normalizeType(card.rewardType)) {
            case RewardTypes.ITEM -> !card.revealedItem.isEmpty();
            case RewardTypes.EXPERIENCE -> card.revealedCount <= Integer.MAX_VALUE - player.totalExperience;
            case RewardTypes.TIDE -> true;
            case RewardTypes.EFFECT -> {
                ResourceLocation id = ResourceLocation.tryParse(card.rewardTarget);
                yield id != null && BuiltInRegistries.MOB_EFFECT.getHolder(id).isPresent();
            }
            case RewardTypes.CURRENCY -> {
                CurrencyRef ref = RewardTypes.parseCurrencyTarget(card.rewardTarget);
                yield ref != null && TidalCurrencyApi.canGrant(ref);
            }
            case RewardTypes.MODIFIER -> RewardTypes.isKnownModifier(card.rewardTarget);
            default -> false;
        };
    }

    private static boolean grantReward(ServerPlayer player, PlayerTidalData data, CardData card,
                                       List<PreparedObservation> extraReveals) {
        int amount = Math.max(1, card.revealedCount);
        return switch (RewardTypes.normalizeType(card.rewardType)) {
            case RewardTypes.ITEM -> {
                ItemStack reward = card.revealedItem.copy();
                reward.setCount(amount);
                RewardDelivery.giveOrDrop(player, reward);
                yield true;
            }
            case RewardTypes.EXPERIENCE -> {
                int before = player.totalExperience;
                player.giveExperiencePoints(amount);
                yield player.totalExperience > before;
            }
            case RewardTypes.EFFECT -> {
                ResourceLocation id = ResourceLocation.tryParse(card.rewardTarget);
                var holder = id == null ? null : BuiltInRegistries.MOB_EFFECT.getHolder(id).orElse(null);
                if (holder == null) yield false;
                yield player.addEffect(new MobEffectInstance(holder, Math.clamp(card.rewardDuration, 20, TidalPoolsConfig.MAX_COUNT * 20),
                        Math.clamp(card.rewardAmplifier, 0, 255)));
            }
            case RewardTypes.CURRENCY -> {
                CurrencyRef ref = RewardTypes.parseCurrencyTarget(card.rewardTarget);
                yield ref != null && TidalCurrencyApi.grant(player, ref, amount);
            }
            case RewardTypes.TIDE -> {
                data.tideValue = (int) Math.min(Integer.MAX_VALUE, (long) data.tideValue + amount);
                yield true;
            }
            case RewardTypes.MODIFIER -> grantModifier(data, card.rewardTarget, amount, card.rewardValue, extraReveals);
            default -> false;
        };
    }

    private static boolean grantModifier(PlayerTidalData data, String modifier, int amount, int value,
                                         List<PreparedObservation> extraReveals) {
        switch (modifier) {
            case RewardTypes.FREE_OBSERVE -> data.freeObserveUses = saturatingAdd(data.freeObserveUses, amount);
            case RewardTypes.OBSERVE_DISCOUNT -> {
                data.observeDiscountUses = saturatingAdd(data.observeDiscountUses, amount);
                data.observeDiscountPercent = Math.max(data.observeDiscountPercent, Math.max(1, Math.min(100, value)));
            }
            case RewardTypes.PRESERVE_CHARGE -> data.bonusPreserveUses = saturatingAdd(data.bonusPreserveUses, amount);
            case RewardTypes.EXTRA_REVEAL -> {
                for (PreparedObservation extra : extraReveals) {
                    assignReward(data.cards[extra.index()], extra);
                }
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private static int saturatingAdd(int left, int right) {
        return (int) Math.min(Integer.MAX_VALUE, (long) Math.max(0, left) + Math.max(0, right));
    }

    private static String encodedRedeemCurrency(CardData card) {
        return card.redeemCurrency == null ? "" : RewardTypes.currencyTarget(card.redeemCurrency);
    }

    private static void sendCardUpdate(ServerPlayer player, int index, CardData card) {
        PlayerTidalData data = getOrCreateData(player);
        if (!isConnected(player) || !data.isAccessibleCard(index, TrsSetConfig.getTotalCardCount())) return;
        CompoundTag tag = itemStackToTag(card.revealedItem, player.registryAccess());
        CardPayload payload = new CardPayload(card.state.ordinal(), card.previewLevel, card.revealedLevel, tag,
                card.rewardType, card.rewardTarget, card.rewardDuration, card.rewardAmplifier, card.rewardValue,
                card.revealedCount, card.buyPrice, card.spinResult, card.randomLevel, card.preserved, encodedRedeemCurrency(card));
        PacketDistributor.sendToPlayer(player, new UpdateCardPayload(index, payload, data.tideValue, preserveRemaining(data),
                data.freeObserveUses, data.observeDiscountUses, data.observeDiscountPercent));
    }

    private static int preserveRemaining(PlayerTidalData data) {
        return (int) Math.clamp((long) TrsSetConfig.getPreserveLimitPerRefresh() + data.bonusPreserveUses - data.preserveUses, 0L, Integer.MAX_VALUE);
    }


    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        sendConfigSync(player);
        StarterCardManager.ensureStarterCard(player);
        PlayerTidalData data = getOrCreateData(player);
        TidalPayments.retryRefunds(player, data);
        if (RewardDelivery.retryPending(player, data)) checkpointPlayerData(player, data);
        if (data.recoveredSpin) {
            data.recoveredSpin = false;
            checkpointPlayerData(player, data);
        }
        boolean activeBeforeRefresh = data.activeThisCycle;
        if (TidalManager.checkRefresh(player, data)) {
            savePlayerData(player, data);
            if (shouldNotifyDailyRefresh(player, activeBeforeRefresh)) {
                sendDailyRefreshMessage(player);
            }
        }
    }

    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        UUID id = player.getUUID();
        PlayerTidalData data = runtimeData.get(id);
        try {
            if (data != null && data.spinSession != null) settleSpinSession(player, data.spinSession);
        } catch (RuntimeException error) {
            LOGGER.error("Failed to finalize TRS spin for {} on logout", id, error);
        } finally {
            if (data != null) savePlayerData(player, data);
            runtimeData.remove(id);
            cardViews.remove(id);
            sentConfigVersions.remove(id);
        }
    }

    public static void onPlayerClone(PlayerEvent.Clone event) {
        CompoundTag originalData = event.getOriginal().getPersistentData();
        if (originalData.contains("trs_tidal", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            event.getEntity().getPersistentData().put("trs_tidal", originalData.getCompound("trs_tidal").copy());
        }
        StarterCardManager.copyPersistentState(event.getOriginal(), event.getEntity());
        if (event.getEntity() instanceof ServerPlayer replacement) {
            cardViews.remove(replacement.getUUID());
            PlayerTidalData cached = runtimeData.get(replacement.getUUID());
            if (cached != null) savePlayerData(replacement, cached);
        }
    }

    public static void onServerStopping(ServerStoppingEvent event) {
        try {
            for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
                try {
                    PlayerTidalData data = runtimeData.get(player.getUUID());
                    if (data != null && data.spinSession != null) settleSpinSession(player, data.spinSession);
                    if (data != null) savePlayerData(player, data);
                } catch (RuntimeException error) {
                    LOGGER.error("Failed to finalize TRS data for {} during shutdown", player.getUUID(), error);
                }
            }
        } finally {
            TidalAnalytics.shutdown();
        }
    }

    public static void onServerStarting(ServerStartingEvent event) {
        try {
            loadServerConfigs(event.getServer());
        } catch (RuntimeException invalid) {
            LOGGER.error("TRS configuration failed startup validation; retaining loaded configuration", invalid);
        }
        TidalAnalytics.init(FMLPaths.CONFIGDIR.get().resolve("trs"));
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        runtimeData.clear();
        cardViews.clear();
        sentConfigVersions.clear();
        TidalPoolsConfig.invalidateCaches();
        TidalAnalytics.shutdown();
    }


    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("trs")
                        .then(Commands.literal("try")
                                .requires(source -> source.hasPermission(2))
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
                        .then(Commands.literal("reload")
                                .requires(source -> source.hasPermission(2))
                                .executes(ctx -> reloadConfigs(ctx.getSource())))
                        .then(Commands.literal("config")
                                .requires(source -> source.hasPermission(2))
                                .executes(ctx -> openConfigEditor(ctx.getSource(), 1)))
                        .then(Commands.literal("refresh")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.literal("self")
                                        .executes(ctx -> {
                                            var source = ctx.getSource();
                                            var entity = source.getEntity();
                                            if (!(entity instanceof ServerPlayer player)) {
                                                source.sendFailure(Component.translatable("command.trs.only_player"));
                                                return 0;
                                            }
                                            return refreshPlayerCards(source, player);
                                        }))
                                .then(Commands.literal("player")
                                        .then(Commands.argument("target", EntityArgument.player())
                                                .executes(ctx -> refreshPlayerCards(ctx.getSource(), EntityArgument.getPlayer(ctx, "target"))))))
                        .then(Commands.literal("doctor")
                                .requires(source -> source.hasPermission(2))
                                .executes(ctx -> runDoctor(ctx.getSource())))
                        .then(Commands.literal("mode")
                                .then(Commands.literal("get")
                                        .requires(source -> source.hasPermission(2))
                                        .executes(ctx -> getObserveMode(ctx.getSource())))
                                .then(Commands.literal("set")
                                        .requires(source -> source.hasPermission(2))
                                        .then(Commands.literal("manual").executes(ctx -> setObserveMode(ctx.getSource(), "manual")))
                                        .then(Commands.literal("random_single").executes(ctx -> setObserveMode(ctx.getSource(), "random_single")))
                                        .then(Commands.literal("blind_level").executes(ctx -> setObserveMode(ctx.getSource(), "blind_level")))))
                        .then(Commands.literal("stats")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.literal("player")
                                        .then(Commands.argument("target", EntityArgument.player())
                                                .executes(ctx -> showPlayerStats(ctx.getSource(), EntityArgument.getPlayer(ctx, "target")))))
                                .then(Commands.literal("export")
                                        .executes(ctx -> exportObservationRecords(ctx.getSource()))))
        );
    }

    private static int openConfigEditor(net.minecraft.commands.CommandSourceStack source, int level) {
        var entity = source.getEntity();
        if (!(entity instanceof ServerPlayer player)) {
            source.sendFailure(Component.translatable("command.trs.only_player"));
            return 0;
        }
        sendConfigEditor(player, level, "");
        return 1;
    }

    private static void handleConfigEditorActionRequest(ServerPlayer player, ConfigEditorActionPayload payload) {
        int level = payload.level();
        if (level < 1 || level > 5) return;
        if (payload.action() == ConfigEditorActionPayload.ACTION_SELECT_LEVEL) {
            sendConfigEditor(player, level, "", 0, -1);
        } else if (payload.action() == ConfigEditorActionPayload.ACTION_RELOAD) {
            boolean loaded = reloadConfigs(player.createCommandSourceStack()) != 0;
            sendConfigEditor(player, level, loaded ? "OK" : "screen.trs.config.reload_failed",
                    payload.scrollOffset(), payload.selectedEntryIndex());
        }
    }

    private static void handleSaveConfigPoolRequest(ServerPlayer player, SaveConfigPoolPayload payload) {
        if (payload.level() < 1 || payload.level() > 5) return;
        int level = payload.level();
        try {
            Path configDir = FMLPaths.CONFIGDIR.get().resolve("trs");
            Path poolsPath = ConfigJson5.configPath(configDir, "tidal_pools");
            String diskRevision = ConfigFingerprint.of(Files.readString(poolsPath, java.nio.charset.StandardCharsets.UTF_8));
            if (!diskRevision.equals(payload.expectedRevision())) {
                sendSaveFailure(player, payload.requestId(), "screen.trs.config.conflict");
                return;
            }
            List<TidalPoolsConfig.EditableRewardEntry> entries = new ArrayList<>(payload.entries().size());
            for (SaveConfigPoolPayload.EntryPayload entry : payload.entries()) {
                TidalPoolsConfig.EditableRewardEntry editable = new TidalPoolsConfig.EditableRewardEntry(
                        entry.originalIndex(), entry.rewardType(), entry.selectorType(),
                        normalizeSelectorValue(entry.selectorType(), entry.selectorValue()),
                        entry.rewardValue(), entry.weight(), entry.countMin(), entry.countMax(), entry.priceMin(), entry.priceMax(),
                        !entry.componentsJson().isBlank() || !entry.customDataJson().isBlank(),
                        entry.componentsJson(), entry.customDataJson());
                validateEditableReward(editable);
                entries.add(editable);
            }
            TidalPoolsConfig.replaceRewardPool(poolsPath, level, entries, player.registryAccess());
            if (reloadConfigs(player.createCommandSourceStack()) == 0) {
                sendSaveFailure(player, payload.requestId(), "screen.trs.config.reload_failed");
                return;
            }
            int selected = Math.max(0, Math.min(payload.selectedPosition(), entries.size() - 1));
            OpenConfigScreenPayload snapshot = configEditorSnapshot(player, level, "OK", Math.max(0, selected - 4), selected);
            PacketDistributor.sendToPlayer(player, new ConfigPoolSaveResultPayload(payload.requestId(), true, "OK", snapshot));
        } catch (Exception ex) {
            LOGGER.warn("Failed to apply TRS reward-pool draft", ex);
            sendSaveFailure(player, payload.requestId(), ex.getMessage() == null ? "Failed" : ex.getMessage());
        }
    }

    private static void sendSaveFailure(ServerPlayer player, long requestId, String status) {
        PacketDistributor.sendToPlayer(player, new ConfigPoolSaveResultPayload(requestId, false, status, null));
    }


    private static void validateEditableReward(TidalPoolsConfig.EditableRewardEntry entry) {
        if (!RewardTypes.EDITOR_TYPES.contains(entry.rewardType())) {
            throw new IllegalArgumentException("screen.trs.config.error.type_invalid");
        }
        String rewardType = entry.rewardType();
        String selectorType = entry.selectorType();
        String selectorValue = normalizeSelectorValue(selectorType, entry.selectorValue());
        if (RewardTypes.ITEM.equals(rewardType)) {
            if (!"id".equals(selectorType) && !"tag".equals(selectorType)) {
                throw new IllegalArgumentException("screen.trs.config.error.type_invalid");
            }
            ResourceLocation id = ResourceLocation.tryParse(selectorValue);
            if (id == null) throw new IllegalArgumentException("screen.trs.config.error.selector_invalid");
            if ("id".equals(selectorType) && BuiltInRegistries.ITEM.get(id) == Items.AIR) {
                throw new IllegalArgumentException("screen.trs.config.error.item_missing");
            }
            if ("tag".equals(selectorType) && BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, id)).isEmpty()) {
                throw new IllegalArgumentException("screen.trs.config.error.tag_missing");
            }
        } else if (RewardTypes.EFFECT.equals(rewardType)) {
            ResourceLocation id = ResourceLocation.tryParse(selectorValue);
            if (id == null || !BuiltInRegistries.MOB_EFFECT.containsKey(id)) {
                throw new IllegalArgumentException("screen.trs.config.error.effect_invalid");
            }
            if (entry.rewardValue() < 1 || entry.rewardValue() > 256) {
                throw new IllegalArgumentException("screen.trs.config.error.effect_level");
            }
        } else if (RewardTypes.CURRENCY.equals(rewardType)) {
            if (RewardTypes.parseCurrencyTarget(selectorValue) == null) {
                throw new IllegalArgumentException("screen.trs.config.error.currency_invalid");
            }
        } else if (RewardTypes.MODIFIER.equals(rewardType)) {
            if (!RewardTypes.isKnownModifier(selectorValue)) {
                throw new IllegalArgumentException("screen.trs.config.error.modifier_invalid");
            }
            if (RewardTypes.OBSERVE_DISCOUNT.equals(selectorValue)
                    && (entry.rewardValue() < 1 || entry.rewardValue() > 100)) {
                throw new IllegalArgumentException("screen.trs.config.error.discount_value");
            }
        }
        if (entry.rewardValue() < 0) {
            throw new IllegalArgumentException("screen.trs.config.error.value_positive");
        }
        if (entry.weight() < 1) {
            throw new IllegalArgumentException("screen.trs.config.error.weight_positive");
        }
        if (entry.countMin() < 1 || entry.countMax() < 1) {
            throw new IllegalArgumentException("screen.trs.config.error.count_positive");
        }
        if (entry.countMin() > entry.countMax()) {
            throw new IllegalArgumentException("screen.trs.config.error.count_order");
        }
        if (entry.priceMin() < 1 || entry.priceMax() < 1) {
            throw new IllegalArgumentException("screen.trs.config.error.price_positive");
        }
        if (entry.priceMin() > entry.priceMax()) {
            throw new IllegalArgumentException("screen.trs.config.error.price_order");
        }
    }

    private static String normalizeSelectorValue(String selectorType, String selectorValue) {
        String value = selectorValue == null ? "" : selectorValue.trim();
        return "tag".equals(selectorType) && value.startsWith("#") ? value.substring(1) : value;
    }


    private static void sendConfigEditor(ServerPlayer player, int level, String status) {
        sendConfigEditor(player, level, status, 0, -1);
    }

    private static void sendConfigEditor(ServerPlayer player, int level, String status, int scrollOffset, int selectedEntryIndex) {
        sendConfigSync(player);
        PacketDistributor.sendToPlayer(player, configEditorSnapshot(player, level, status, scrollOffset, selectedEntryIndex));
    }

    private static OpenConfigScreenPayload configEditorSnapshot(ServerPlayer player, int level, String status,
                                                               int scrollOffset, int selectedEntryIndex) {
        int clampedLevel = clampLevel(level);
        List<OpenConfigScreenPayload.EntryPayload> entries = TidalPoolsConfig.getEditableRewardPool(clampedLevel).stream()
                .map(entry -> new OpenConfigScreenPayload.EntryPayload(
                        entry.index(),
                        entry.rewardType(),
                        entry.selectorType(),
                        entry.selectorValue(),
                        entry.rewardValue(),
                        entry.weight(),
                        entry.countMin(),
                        entry.countMax(),
                        entry.priceMin(),
                        entry.priceMax(),
                        entry.advanced(),
                        entry.componentsJson(),
                        entry.customDataJson()
                ))
                .toList();
        return new OpenConfigScreenPayload(clampedLevel, entries, collectInventoryItems(player), status,
                normalizeScrollOffset(scrollOffset, entries.size(), selectedEntryIndex), normalizeSelectedPayloadIndex(entries, selectedEntryIndex), ConfigFingerprint.of(TidalPoolsConfig.getConfiguredRawText()));
    }

    private static int scrollForEntryPosition(int position) {
        return Math.max(0, (position / 6) * 6);
    }

    private static int normalizeSelectedEntryIndex(List<TidalPoolsConfig.EditableRewardEntry> entries, int selectedEntryIndex) {
        if (entries.isEmpty()) {
            return -1;
        }
        for (TidalPoolsConfig.EditableRewardEntry entry : entries) {
            if (entry.index() == selectedEntryIndex) {
                return selectedEntryIndex;
            }
        }
        int fallback = Math.max(0, Math.min(selectedEntryIndex, entries.size() - 1));
        return entries.get(fallback).index();
    }

    private static int normalizeSelectedPayloadIndex(List<OpenConfigScreenPayload.EntryPayload> entries, int selectedEntryIndex) {
        if (selectedEntryIndex < 0) {
            return -1;
        }
        for (OpenConfigScreenPayload.EntryPayload entry : entries) {
            if (entry.index() == selectedEntryIndex) {
                return selectedEntryIndex;
            }
        }
        return -1;
    }

    private static int normalizeScrollOffset(int scrollOffset, int entryCount, int selectedEntryIndex) {
        int max = Math.max(0, entryCount - 6);
        int normalized = Math.max(0, Math.min(max, scrollOffset));
        if (selectedEntryIndex >= 0 && (selectedEntryIndex < normalized || selectedEntryIndex >= normalized + 6)) {
            normalized = Math.max(0, Math.min(max, (selectedEntryIndex / 6) * 6));
        }
        return normalized;
    }

    private static List<OpenConfigScreenPayload.InventoryItemPayload> collectInventoryItems(ServerPlayer player) {
        List<OpenConfigScreenPayload.InventoryItemPayload> items = new ArrayList<>();
        for (int slot = 0; slot < player.getInventory().items.size(); slot++) {
            addInventorySlot(slot, player.getInventory().items.get(slot), player.registryAccess(), items);
        }
        return items;
    }

    private static void addInventorySlot(int slot, ItemStack stack, HolderLookup.Provider registries, List<OpenConfigScreenPayload.InventoryItemPayload> items) {
        if (stack.isEmpty()) {
            items.add(new OpenConfigScreenPayload.InventoryItemPayload(slot, "", "", 0, "", ""));
            return;
        }
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String componentsJson = itemComponentsJson(stack, registries);
        items.add(new OpenConfigScreenPayload.InventoryItemPayload(slot, itemId.toString(), stack.getHoverName().getString(), stack.getCount(), componentsJson, itemCustomDataJson(componentsJson)));
    }

    private static String itemComponentsJson(ItemStack stack, HolderLookup.Provider registries) {
        if (stack.isEmpty() || registries == null) {
            return "";
        }
        return ItemStack.CODEC
                .encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), stack)
                .result()
                .filter(JsonElement::isJsonObject)
                .map(JsonElement::getAsJsonObject)
                .filter(json -> json.has("components") && json.get("components").isJsonObject())
                .map(json -> json.getAsJsonObject("components").toString())
                .orElse("");
    }

    private static String itemCustomDataJson(String componentsJson) {
        if (componentsJson == null || componentsJson.isBlank()) {
            return "";
        }
        try {
            JsonObject components = com.google.gson.JsonParser.parseString(componentsJson).getAsJsonObject();
            if (components.has("minecraft:custom_data") && components.get("minecraft:custom_data").isJsonObject()) {
                return components.getAsJsonObject("minecraft:custom_data").toString();
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private static int clampLevel(int level) {
        return Math.max(1, Math.min(5, level));
    }

    private static int refreshPlayerCards(net.minecraft.commands.CommandSourceStack source, ServerPlayer player) {
        PlayerTidalData data = getOrCreateData(player);
        TidalManager.forceRefresh(player, data);
        savePlayerData(player, data);
        invalidateCardView(player);
        source.sendSuccess(() -> Component.translatable("command.trs.refresh_success", player.getGameProfile().getName()), true);
        return 1;
    }

    private static int getObserveMode(net.minecraft.commands.CommandSourceStack source) {
        source.sendSuccess(() -> Component.translatable("command.trs.mode_current", TrsSetConfig.getObserveMode()), false);
        return 1;
    }

    private static int setObserveMode(net.minecraft.commands.CommandSourceStack source, String mode) {
        Path configDir = FMLPaths.CONFIGDIR.get().resolve("trs");
        try {
            Files.createDirectories(configDir);
            Path setPath = ConfigJson5.configPath(configDir, "trsset");
            TrsSetConfig.setObserveModeAndSave(setPath, mode);
            syncReloadedConfig(source.getServer());
            source.sendSuccess(() -> Component.translatable("command.trs.mode_set", mode), true);
            return 1;
        } catch (Exception ex) {
            LOGGER.error("Failed to set TRS observe mode", ex);
            source.sendFailure(Component.translatable("command.trs.mode_set_failed", ex.getMessage()));
            return 0;
        }
    }

    private static int showPlayerStats(net.minecraft.commands.CommandSourceStack source, ServerPlayer player) {
        TidalAnalytics.Stats stats = TidalAnalytics.getStats(player);
        source.sendSuccess(() -> Component.translatable("command.trs.stats_player",
                stats.playerName, stats.observe, stats.redeem, stats.abandon, stats.spin), false);
        return 1;
    }

    private static int exportObservationRecords(net.minecraft.commands.CommandSourceStack source) {
        Path path = TidalAnalytics.observationsPath();
        source.sendSuccess(() -> Component.translatable("command.trs.stats_export", path.toAbsolutePath().toString()), false);
        return 1;
    }

    private static int runDoctor(net.minecraft.commands.CommandSourceStack source) {
        List<String> issues = new ArrayList<>();
        Path configDir = FMLPaths.CONFIGDIR.get().resolve("trs");
        try {
            TidalLevelsConfig.getConfiguredLevelsSnapshot();
        } catch (Exception ex) {
            issues.add("tidal_levels not loaded or invalid: " + ex.getMessage());
        }
        try {
            TrsSetConfig.getVisibleLevelSlots();
        } catch (Exception ex) {
            issues.add("trsset not loaded or invalid: " + ex.getMessage());
        }
        try {
            TidalSpinConfig.enabled();
        } catch (Exception ex) {
            issues.add("tidal_spin not loaded or invalid: " + ex.getMessage());
        }
        try {
            HolderLookup.Provider registries = source.registryAccess();
            issues.addAll(TidalPoolsConfig.diagnose(registries));
        } catch (Exception ex) {
            issues.add("tidal_pools not loaded or invalid: " + ex.getMessage());
        }
        if (issues.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("command.trs.doctor_ok"), false);
            return 1;
        }
        source.sendFailure(Component.translatable("command.trs.doctor_found", issues.size()));
        int max = Math.min(issues.size(), 12);
        for (int i = 0; i < max; i++) {
            String issue = issues.get(i);
            source.sendFailure(Component.literal(" - " + issue));
        }
        if (issues.size() > max) {
            source.sendFailure(Component.translatable("command.trs.doctor_more", issues.size() - max));
            for (int i = max; i < issues.size(); i++) {
                LOGGER.warn("[TRS Doctor] {}", issues.get(i));
            }
        }
        return 0;
    }

    private static void loadServerConfigs(net.minecraft.server.MinecraftServer server) {
        Path configDir = FMLPaths.CONFIGDIR.get().resolve("trs");
        try {
            Files.createDirectories(configDir);
            Path levelsPath = ConfigJson5.configPath(configDir, "tidal_levels");
            Path poolsPath = ConfigJson5.configPath(configDir, "tidal_pools");
            Path setPath = ConfigJson5.configPath(configDir, "trsset");
            Path spinPath = ConfigJson5.configPath(configDir, "tidal_spin");
            Runnable levels = TidalLevelsConfig.prepareServerReload(levelsPath);
            Runnable pools = TidalPoolsConfig.prepareReload(poolsPath, server.registryAccess());
            Runnable settings = TrsSetConfig.prepareReload(setPath);
            Runnable spin = TidalSpinConfig.prepareReload(spinPath);
            levels.run();
            pools.run();
            settings.run();
            spin.run();
        } catch (java.io.IOException error) {
            throw new IllegalStateException("Unable to load TRS configurations", error);
        }
    }

    private static int reloadConfigs(net.minecraft.commands.CommandSourceStack source) {
        try {
            loadServerConfigs(source.getServer());
            for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {
                sendConfigSync(player);
                clearObservationPreviews(player);
                invalidateCardView(player);
            }
            source.sendSuccess(() -> Component.translatable("command.trs.reload_success"), true);
            return 1;
        } catch (Exception ex) {
            LOGGER.error("Failed to reload TRS configs", ex);
            source.sendFailure(Component.translatable("command.trs.reload_failed_keep_old", ex.getMessage()));
            return 0;
        }
    }


    private static void syncReloadedConfig(net.minecraft.server.MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendConfigSync(player);
            clearObservationPreviews(player);
            invalidateCardView(player);
        }
    }

    private static void clearObservationPreviews(ServerPlayer player) {
        PlayerTidalData data = getOrCreateData(player);
        boolean changed = false;
        for (CardData card : data.cards) {
            if (card.state == CardData.State.GRAY && card.previewLevel > 0) {
                card.previewLevel = -1;
                changed = true;
            }
        }
        if (changed) savePlayerData(player, data);
    }

    public static PlayerTidalData getOrCreateData(ServerPlayer player) {
        UUID uuid = player.getUUID();
        PlayerTidalData cached = runtimeData.get(uuid);
        if (cached != null) {
            cached.ensureCardCount(TrsSetConfig.getTotalCardCount());
            return cached;
        }
        PlayerTidalData newData;
        CompoundTag tag = player.getPersistentData().getCompound("trs_tidal");
        if (!tag.isEmpty()) {
            newData = PlayerTidalData.fromTag(tag, player.registryAccess());
        } else {
            newData = new PlayerTidalData();
        }
        newData.ensureCardCount(TrsSetConfig.getTotalCardCount());
        runtimeData.put(uuid, newData);
        return newData;
    }

    public static void savePlayerData(ServerPlayer player, PlayerTidalData data) {
        CompoundTag tag = new CompoundTag();
        data.toTag(tag, player.registryAccess());
        player.getPersistentData().put("trs_tidal", tag);
        runtimeData.put(player.getUUID(), data);
    }

    public static void checkpointPlayerData(ServerPlayer player, PlayerTidalData data) {
        savePlayerData(player, data);
        // The integrated owner loads from level.dat; dedicated players load from playerdata.
        var server = player.server;
        var players = server.getPlayerList();
        players.save(player);
        if (server.isSingleplayerOwner(player.getGameProfile())) {
            server.storageSource.saveDataTag(server.registryAccess(), server.getWorldData(), players.getSingleplayerData());
        }
    }

    public static int redeemLegacySpinVoucher(ServerPlayer player) {
        PlayerTidalData data = getOrCreateData(player);
        int before = data.tideValue;
        int gain = TidalSpinConfig.modeCost(SPIN_MODE_SHALLOW);
        int added = Math.max(0, Math.min(gain, TidalSpinConfig.stage3Max() - before));
        data.tideValue = before + added;
        if (added > 0) {
            savePlayerData(player, data);
        }
        return added;
    }

    public static void openHistory(ServerPlayer player) {
        List<OpenHistoryPayload.Entry> entries = new ArrayList<>();
        for (PlayerTidalData.RecentResult result : getOrCreateData(player).getRecentResults(TrsSetConfig.getHistoryLimit())) {
            entries.add(new OpenHistoryPayload.Entry(result.action(), result.timestamp(), result.level(),
                    itemStackToTag(result.primary(), player.registryAccess()), result.primary().getCount(),
                    itemStackToTag(result.secondary(), player.registryAccess()), result.secondary().getCount(),
                    result.detailA(), result.detailB(), result.rewardType()));
        }
        PacketDistributor.sendToPlayer(player, new OpenHistoryPayload(entries));
    }

    private static boolean playerHasObservationCard(ServerPlayer player) {
        return PlayerInventoryAccess.hasObservationCard(player);
    }

    private static void sendConfigSync(ServerPlayer player) {
        TrsConfigSyncPayload snapshot = TrsConfigSyncPayload.fromServerConfig();
        if (snapshot.revision().equals(sentConfigVersions.get(player.getUUID()))) return;
        PacketDistributor.sendToPlayer(player, snapshot);
        sentConfigVersions.put(player.getUUID(), snapshot.revision());
    }

    private static boolean consumeObserveRequirement(ServerPlayer player, PlayerTidalData data, int level,
                                                     CurrencyRef currency, int amount, boolean creativeBypass) {
        if (creativeBypass || amount == 0) return true;
        if (data.freeObserveUses > 0) {
            data.freeObserveUses--;
            return true;
        }
        boolean discounted = data.observeDiscountUses > 0 && data.observeDiscountPercent > 0;
        int adjusted = discounted ? (int) (((long) amount * (100 - data.observeDiscountPercent) + 99) / 100) : amount;
        if (adjusted > 0 && consumeVoucher(player, TidalVoucherItem.VoucherType.OBSERVE, level)) return true;
        if (!tryConsumeCurrency(player, currency, adjusted)) return false;
        if (discounted) consumeObserveDiscountUse(data);
        return true;
    }

    private static void consumeObserveDiscountUse(PlayerTidalData data) {
        data.observeDiscountUses--;
        if (data.observeDiscountUses <= 0) {
            data.observeDiscountUses = 0;
            data.observeDiscountPercent = 0;
        }
    }

    private static boolean consumeVoucher(ServerPlayer player, TidalVoucherItem.VoucherType voucherType, int level) {
        ItemLike voucher = switch (voucherType) {
            case OBSERVE -> ModItems.getObserveVoucher(level);
            case REDEEM -> ModItems.getRedeemVoucher(level);
            case SPIN -> ModItems.SPIN_VOUCHER.get();
        };
        return PlayerInventoryAccess.consumeOne(player, stack -> stack.is(voucher.asItem()));
    }

    private static boolean tryConsumeCurrency(ServerPlayer player, CurrencyRef currency, int amount) {
        return TidalCurrencyApi.consume(player, currency, amount);
    }


    private static CompoundTag itemStackToTag(ItemStack stack, HolderLookup.Provider registries) {
        if (stack == null || stack.isEmpty()) {
            return new CompoundTag();
        }
        ItemStack displayPrototype = stack.copy();
        displayPrototype.setCount(1);
        Tag saved = displayPrototype.saveOptional(registries);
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
        boolean activeBeforeRefresh = data.activeThisCycle;
        if (TidalManager.checkRefresh(player, data)) {
            savePlayerData(player, data);
            invalidateCardView(player);
            if (shouldNotifyDailyRefresh(player, activeBeforeRefresh)) {
                sendDailyRefreshMessage(player);
            }
        }
        tickPassiveObservation(player, data);
    }

    private static void tickPassiveObservation(ServerPlayer player, PlayerTidalData data) {
        if (!TrsSetConfig.passiveObserveEnabled() || !playerHasObservationCard(player)) {
            return;
        }
        int cycleLimit = TrsSetConfig.getPassiveObserveLimitPerRefresh();
        long intervalSeconds = TrsSetConfig.getPassiveObserveIntervalMinutes() * 60L;
        long previous = data.passiveObserveOnlineSeconds;
        boolean ready = data.tickPassiveClock(intervalSeconds, cycleLimit);
        if (previous != data.passiveObserveOnlineSeconds) {
            var persistent = player.getPersistentData();
            if (persistent.contains("trs_tidal", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                persistent.getCompound("trs_tidal").putLong("PassiveObserveSeconds", data.passiveObserveOnlineSeconds);
            } else {
                savePlayerData(player, data);
            }
        }
        if (!ready) return;

        long tick = player.serverLevel().getGameTime();
        if (tick < data.nextPassiveAttemptTick) return;
        int revealed = performPassiveObservation(player, data, cycleLimit - data.passiveObservedThisCycle);
        if (revealed > 0) data.spendPassiveInterval(intervalSeconds);
        else data.nextPassiveAttemptTick = tick + 20L * 60L;
        savePlayerData(player, data);
        if (revealed > 0) {
            player.displayClientMessage(Component.translatable("message.trs.passive_observe", revealed), true);
        }
    }

    private static int performPassiveObservation(ServerPlayer player, PlayerTidalData data, int remainingLimit) {
        List<Integer> grayCards = new ArrayList<>();
        for (int i = 0; i < data.accessibleCardCount(TrsSetConfig.getTotalCardCount()); i++) {
            if (data.cards[i] != null && data.cards[i].state == CardData.State.GRAY) {
                grayCards.add(i);
            }
        }
        if (grayCards.isEmpty() || remainingLimit <= 0) {
            return 0;
        }

        int min = TrsSetConfig.getPassiveObserveCountMin();
        int max = Math.max(min, TrsSetConfig.getPassiveObserveCountMax());
        int requested = min + RANDOM.nextInt(max - min + 1);
        int targetCount = Math.min(requested, Math.min(remainingLimit, grayCards.size()));
        int maxLevel = TrsSetConfig.getPassiveObserveMaxLevel();
        int higherChance = TrsSetConfig.getPassiveObserveHigherLevelChancePercent();

        int revealed = 0;
        for (int n = 0; n < targetCount; n++) {
            int listIndex = RANDOM.nextInt(grayCards.size());
            int cardIndex = grayCards.remove(listIndex);
            int level = 1;
            if (maxLevel > 1 && RANDOM.nextInt(100) < higherChance) {
                level = 2 + RANDOM.nextInt(maxLevel - 1);
            }
            PreparedObservation observation = prepareObservation(player, cardIndex, level);
            if (observation == null) break;
            CardData card = data.cards[cardIndex];
            assignReward(card, observation);
            card.spinResult = -1;
            card.preserved = false;
            data.passiveObservedThisCycle++;
            sendCardUpdate(player, cardIndex, card);
            revealed++;
        }
        return revealed;
    }

    private static void sendDailyRefreshMessage(ServerPlayer player) {
        if (TrsSetConfig.enableDailyRefreshMessage()) {
            player.sendSystemMessage(Component.translatable("message.trs.refresh.daily"));
        }
    }

    public static void sendForcedRefreshMessage(ServerPlayer player) {
        if (TrsSetConfig.enableForcedRefreshMessage()
                && (TrsSetConfig.broadcastWithoutCard() || playerHasObservationCard(player))) {
            player.sendSystemMessage(Component.translatable("message.trs.refresh.manual_test"));
        }
    }

    private static boolean shouldNotifyDailyRefresh(ServerPlayer player, boolean activeBeforeRefresh) {
        return activeBeforeRefresh && (TrsSetConfig.broadcastWithoutCard() || playerHasObservationCard(player));
    }

    public static void invalidateCardView(ServerPlayer player) {
        if (cardViews.remove(player.getUUID()) != null && isConnected(player)) {
            PacketDistributor.sendToPlayer(player, new CloseScreenPayload());
        }
    }

}
