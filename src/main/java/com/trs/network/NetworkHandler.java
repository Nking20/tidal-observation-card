package com.trs.network;

import com.mojang.logging.LogUtils;
import com.trs.config.EditableConfigFile;
import com.trs.config.TidalPoolsConfig;
import com.trs.config.TidalSpinConfig;
import com.trs.config.TrsSetConfig;
import com.trs.data.CardData;
import com.trs.data.PlayerInventoryAccess;
import com.trs.data.PlayerTidalData;
import com.trs.data.RewardDelivery;
import com.trs.data.TidalPayments;
import com.trs.data.StarterCardManager;
import com.trs.data.TidalAnalytics;
import com.trs.data.TidalManager;
import com.trs.data.SpinSession;
import com.trs.network.OpenScreenPayload.CardPayload;
import com.trs.reward.RewardTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Network entry point: payload registration, connection checks, client bridging,
 * player lifecycle and authoritative state synchronization. Business actions are
 * delegated to CardActionHandler, TidalSpinHandler and TidalAdminHandler.
 */
public final class NetworkHandler {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int ACTION_BATCH_OBSERVE = 5;
    private static final int ACTION_START_SPIN = 6;
    private static final int ACTION_PRESERVE = 7;
    private static final int SPIN_MODE_SHALLOW = 1;
    private static final Map<UUID, PlayerTidalData> runtimeData = new HashMap<>();
    private static final Map<UUID, CardView> cardViews = new HashMap<>();
    private static final Map<UUID, String> sentConfigVersions = new HashMap<>();
    private static final Map<UUID, ActionBarQueue<Component>> actionBarQueues = new HashMap<>();
    private static final ClientPayloadBridge CLIENT_PAYLOAD_BRIDGE = createClientPayloadBridge();

    private NetworkHandler() {}

    /** Registers common/server payloads on the mod event bus. */
    public static void registerPayloads(final RegisterPayloadHandlersEvent event) {
        final PayloadRegistrar registrar = event.registrar("20");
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
            if (payload.action() != TidalSpinActionPayload.ACTION_SETTLE
                    && (!cardViews.containsKey(player.getUUID()) || !playerHasObservationCard(player))) {
                invalidateCardView(player);
                return;
            }
            try {
                TidalSpinHandler.handleSpinActionRequest(player, payload);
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
            if (isConnected(player) && player.hasPermissions(2)) TidalAdminHandler.handleConfigEditorActionRequest(player, payload);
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
                    if (saving) TidalAdminHandler.syncReloadedConfig(player.server);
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
                TidalAdminHandler.sendSaveFailure(player, payload.requestId(), "screen.trs.config.permission_denied");
                return;
            }
            TidalAdminHandler.handleSaveConfigPoolRequest(player, payload);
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
            if (payload.action() != InteractCardPayload.ACTION_CLOSE && isConnected(player)) {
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
        UUID playerId = player.getUUID();
        CardView view = cardViews.get(playerId);
        if (action == InteractCardPayload.ACTION_CLOSE) {
            if (view != null && view.accepts(payload)) {
                cardViews.remove(playerId);
                PlayerTidalData data = getOrCreateData(player);
                if (data.spinSession != null) TidalSpinHandler.settleSpinSession(player, data.spinSession);
            }
            return;
        }
        if (!playerHasObservationCard(player)) {
            invalidateCardView(player);
            if (action == 0) {
                showActionBar(player, Component.translatable("message.trs.observation_card_required"));
            }
            return;
        }
        if (action != 0) {
            if (view == null || !view.accepts(payload)) return;
            cardViews.put(playerId, new CardView(view.token(), payload.requestId()));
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
            case 1 -> CardActionHandler.handlePreview(player, data, index, level);
            case 2 -> CardActionHandler.handleConfirmObservation(player, data, index);
            case 3 -> CardActionHandler.handlePurchase(player, data, index);
            case 4 -> CardActionHandler.handleAbandon(player, data, index);
            case ACTION_BATCH_OBSERVE -> CardActionHandler.handleBatchObservation(player, data, index, level);
            case ACTION_START_SPIN -> TidalSpinHandler.handleStartSpin(player, data, level);
            case ACTION_PRESERVE -> CardActionHandler.handlePreserve(player, data, index);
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
            c.previewLevel = -1;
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
            TidalSpinHandler.sendSpinUpdate(player, data.spinSession);
        }
    }

    private static String encodedRedeemCurrency(CardData card) {
        return card.redeemCurrency == null ? "" : RewardTypes.currencyTarget(card.redeemCurrency);
    }

    static void sendCardUpdate(ServerPlayer player, int index, CardData card) {
        PlayerTidalData data = getOrCreateData(player);
        if (!isConnected(player) || !data.isAccessibleCard(index, TrsSetConfig.getTotalCardCount())) return;
        CompoundTag tag = itemStackToTag(card.revealedItem, player.registryAccess());
        CardPayload payload = new CardPayload(card.state.ordinal(), card.previewLevel, card.revealedLevel, tag,
                card.rewardType, card.rewardTarget, card.rewardDuration, card.rewardAmplifier, card.rewardValue,
                card.revealedCount, card.buyPrice, card.spinResult, card.randomLevel, card.preserved, encodedRedeemCurrency(card));
        PacketDistributor.sendToPlayer(player, new UpdateCardPayload(index, payload, data.tideValue, preserveRemaining(data),
                data.freeObserveUses, data.observeDiscountUses, data.observeDiscountPercent));
    }

    static int preserveRemaining(PlayerTidalData data) {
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
        actionBarQueues.remove(id);
        PlayerTidalData data = runtimeData.get(id);
        try {
            if (data != null && data.spinSession != null) TidalSpinHandler.settleSpinSession(player, data.spinSession);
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
            actionBarQueues.remove(replacement.getUUID());
            PlayerTidalData cached = runtimeData.get(replacement.getUUID());
            if (cached != null) savePlayerData(replacement, cached);
        }
    }

    public static void onServerStopping(ServerStoppingEvent event) {
        actionBarQueues.clear();
        try {
            for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
                try {
                    PlayerTidalData data = runtimeData.get(player.getUUID());
                    if (data != null && data.spinSession != null) TidalSpinHandler.settleSpinSession(player, data.spinSession);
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
            TidalAdminHandler.loadServerConfigs(event.getServer());
        } catch (RuntimeException invalid) {
            LOGGER.error("TRS configuration failed startup validation; retaining loaded configuration", invalid);
        }
        TidalAnalytics.init(FMLPaths.CONFIGDIR.get().resolve("trs"));
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        actionBarQueues.clear();
        runtimeData.clear();
        cardViews.clear();
        sentConfigVersions.clear();
        TidalPoolsConfig.invalidateCaches();
        TidalAnalytics.shutdown();
    }


    public static void onRegisterCommands(RegisterCommandsEvent event) {
        TidalAdminHandler.onRegisterCommands(event);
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

    static boolean playerHasObservationCard(ServerPlayer player) {
        return PlayerInventoryAccess.hasObservationCard(player);
    }

    static void sendConfigSync(ServerPlayer player) {
        TrsConfigSyncPayload snapshot = TrsConfigSyncPayload.fromServerConfig();
        if (snapshot.revision().equals(sentConfigVersions.get(player.getUUID()))) return;
        PacketDistributor.sendToPlayer(player, snapshot);
        sentConfigVersions.put(player.getUUID(), snapshot.revision());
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
        tickActionBar(player);
        if (player.serverLevel().getGameTime() % 20L != 0L) {
            return;
        }
        PlayerTidalData data = getOrCreateData(player);
        if (cardViews.containsKey(player.getUUID()) && !playerHasObservationCard(player)) {
            invalidateCardView(player);
        }
        boolean activeBeforeRefresh = data.activeThisCycle;
        if (TidalManager.checkRefresh(player, data)) {
            savePlayerData(player, data);
            invalidateCardView(player);
            if (shouldNotifyDailyRefresh(player, activeBeforeRefresh)) {
                sendDailyRefreshMessage(player);
            }
        }
        CardActionHandler.tickPassiveObservation(player, data);
        if (RewardDelivery.retryPending(player, data)) checkpointPlayerData(player, data);
    }

    /** Server-authoritative action-bar feedback shared by TRS's short messages. */
    public static void showActionBar(ServerPlayer player, Component message) {
        if (!isConnected(player)) return;
        actionBarQueues.computeIfAbsent(player.getUUID(), ignored -> new ActionBarQueue<>()).offer(message);
        tickActionBar(player);
    }

    private static void tickActionBar(ServerPlayer player) {
        ActionBarQueue<Component> queue = actionBarQueues.get(player.getUUID());
        if (queue == null) return;
        long tick = player.tickCount;
        Component next = queue.poll(tick);
        if (next != null && isConnected(player)) player.displayClientMessage(next, true);
        if (queue.isIdle(tick)) actionBarQueues.remove(player.getUUID());
    }

    private static void sendDailyRefreshMessage(ServerPlayer player) {
        if (TrsSetConfig.enableDailyRefreshMessage()) {
            showActionBar(player, Component.translatable("message.trs.refresh.daily"));
        }
    }

    public static void sendForcedRefreshMessage(ServerPlayer player) {
        if (TrsSetConfig.enableForcedRefreshMessage()
                && (TrsSetConfig.broadcastWithoutCard() || playerHasObservationCard(player))) {
            showActionBar(player, Component.translatable("message.trs.refresh.manual_test"));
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
