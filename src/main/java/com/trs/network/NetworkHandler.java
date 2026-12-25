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
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import org.slf4j.Logger;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.FriendlyByteBuf;
import io.netty.buffer.Unpooled;
import java.util.Arrays;
import java.util.function.BiConsumer;
import java.util.concurrent.CompletableFuture;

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

    private static final String PROTOCOL = "trs-forge-1201-2";
    private static final long UPLOAD_TIMEOUT_NANOS = 8_000_000_000L;
    private static final Map<UUID, ConfigUpload> configUploads = new HashMap<>();

    private static final class ConfigUpload {
        final int kind, file, total;
        final long requestId, deadline;
        final byte[] bytes;
        int offset;

        ConfigUpload(ConfigUploadChunk first) {
            kind = first.kind();
            file = first.file();
            total = first.total();
            requestId = first.requestId();
            bytes = new byte[total];
            deadline = System.nanoTime() + UPLOAD_TIMEOUT_NANOS;
        }

        boolean accepts(ConfigUploadChunk chunk) {
            return kind == chunk.kind() && file == chunk.file() && requestId == chunk.requestId()
                    && total == chunk.total() && offset == chunk.offset();
        }

        boolean expired() { return System.nanoTime() - deadline >= 0; }
    }
    private static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(new ResourceLocation("trs", "main"))
            .networkProtocolVersion(() -> PROTOCOL)
            .clientAcceptedVersions(PROTOCOL::equals)
            .serverAcceptedVersions(PROTOCOL::equals)
            .simpleChannel();

    /** Each registration fixes the wire direction; all handlers run on the game thread. */
    public static void registerPayloads() {
        register(0, ConfigPoolSaveResultPayload.class, ConfigPoolSaveResultPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_CLIENT, (payload, context) -> context.enqueueWork(() -> CLIENT_PAYLOAD_BRIDGE.configSaveResult(payload)));
        register(1, TrsConfigSyncPayload.class, TrsConfigSyncPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_CLIENT, NetworkHandler::handleConfigSync);
        register(2, OpenScreenPayload.class, OpenScreenPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_CLIENT, NetworkHandler::handleOpenScreen);
        register(3, UpdateCardPayload.class, UpdateCardPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_CLIENT, NetworkHandler::handleUpdateCard);
        register(4, CloseScreenPayload.class, CloseScreenPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_CLIENT, NetworkHandler::handleCloseScreen);
        register(5, TidalSpinPayload.class, TidalSpinPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_CLIENT, NetworkHandler::handleSpinUpdate);
        register(6, OpenConfigScreenPayload.class, OpenConfigScreenPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_CLIENT, NetworkHandler::handleOpenConfigScreen);
        register(7, OpenHistoryPayload.class, OpenHistoryPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_CLIENT, NetworkHandler::handleOpenHistory);
        register(8, TidalActionResultPayload.class, TidalActionResultPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_CLIENT, NetworkHandler::handleActionResult);
        register(9, InteractCardPayload.class, InteractCardPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_SERVER, NetworkHandler::handleInteract);
        register(10, TidalSpinActionPayload.class, TidalSpinActionPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_SERVER, NetworkHandler::handleSpinAction);
        register(11, ConfigEditorActionPayload.class, ConfigEditorActionPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_SERVER, NetworkHandler::handleConfigEditorAction);
        register(12, SaveConfigPoolPayload.class, SaveConfigPoolPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_SERVER, NetworkHandler::handleSaveConfigPool);
        register(13, ConfigFilePayloads.Request.class, ConfigFilePayloads.Request.CODEC, NetworkDirection.PLAY_TO_SERVER, NetworkHandler::handleConfigFile);
        register(14, ConfigFilePayloads.Result.class, ConfigFilePayloads.Result.CODEC, NetworkDirection.PLAY_TO_CLIENT, (payload, context) -> context.enqueueWork(() -> CLIENT_PAYLOAD_BRIDGE.configFileResult(payload)));
        register(15, HistoryActionPayload.class, HistoryActionPayload.STREAM_CODEC, NetworkDirection.PLAY_TO_SERVER, NetworkHandler::handleHistoryAction);
        register(16, ConfigUploadChunk.class, ConfigUploadChunk.CODEC, NetworkDirection.PLAY_TO_SERVER, NetworkHandler::handleConfigUpload);
    }

    private static <T> void register(int id, Class<T> type, PayloadCodec<T> codec, NetworkDirection direction,
                                     BiConsumer<T, PacketContext> handler) {
        CHANNEL.messageBuilder(type, id, direction)
                .encoder(codec::encodeMessage)
                .decoder(codec::decodeMessage)
                .consumerMainThread((payload, supplied) -> {
                    NetworkEvent.Context context = supplied.get();
                    if (context.getDirection() == direction) {
                        try {
                            handler.accept(payload, new PacketContext(context));
                        } catch (RuntimeException failure) {
                            LOGGER.error("TRS packet handler failed for {}", type.getSimpleName(), failure);
                        }
                    }
                    context.setPacketHandled(true);
                })
                .add();
    }

    public static void sendToServer(Object packet) {
        if (packet instanceof ConfigFilePayloads.Request request) {
            sendConfigUpload(request, ConfigFilePayloads.Request.CODEC,
                    ConfigUploadChunk.FILE, request.file(), request.requestId());
        } else if (packet instanceof SaveConfigPoolPayload request) {
            sendConfigUpload(request, SaveConfigPoolPayload.STREAM_CODEC,
                    ConfigUploadChunk.POOL, -1, request.requestId());
        } else {
            CHANNEL.sendToServer(packet);
        }
    }

    private static <T> void sendConfigUpload(T request, PayloadCodec<T> codec, int kind, int file, long requestId) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer(1024, ConfigUploadChunk.MAX_TOTAL_BYTES));
        byte[] bytes;
        try {
            codec.encode(buffer, request);
            if (buffer.readableBytes() <= ConfigUploadChunk.CHUNK_BYTES) {
                CHANNEL.sendToServer(request);
                return;
            }
            bytes = new byte[buffer.readableBytes()];
            buffer.readBytes(bytes);
        } catch (RuntimeException failure) {
            LOGGER.warn("TRS configuration could not be encoded or exceeds the upload limit", failure);
            if (kind == ConfigUploadChunk.POOL) {
                CLIENT_PAYLOAD_BRIDGE.configSaveResult(new ConfigPoolSaveResultPayload(requestId, false,
                        "screen.trs.config.files.too_large", null));
            } else {
                CLIENT_PAYLOAD_BRIDGE.configFileResult(new ConfigFilePayloads.Result(file, requestId,
                        "", "", "", "screen.trs.config.files.too_large"));
            }
            return;
        } finally {
            buffer.release();
        }
        for (int offset = 0; offset < bytes.length; offset += ConfigUploadChunk.CHUNK_BYTES) {
            CHANNEL.sendToServer(new ConfigUploadChunk(kind, file, requestId, bytes.length, offset,
                    Arrays.copyOfRange(bytes, offset, Math.min(bytes.length, offset + ConfigUploadChunk.CHUNK_BYTES))));
        }
    }

    private static void rejectUpload(ServerPlayer player, int kind, int file, long requestId, String error) {
        if (!isConnected(player) || requestId <= 0) return;
        if (kind == ConfigUploadChunk.POOL) {
            TidalAdminHandler.sendSaveFailure(player, requestId, error);
        } else if (kind == ConfigUploadChunk.FILE && EditableConfigFile.byId(file) != null) {
            sendToPlayer(player, new ConfigFilePayloads.Result(file, requestId, "", "", "", error));
        }
    }

    private static void handleConfigUpload(ConfigUploadChunk chunk, PacketContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !isConnected(player)) return;
        UUID uuid = player.getUUID();
        if (!player.hasPermissions(2)) {
            configUploads.remove(uuid);
            rejectUpload(player, chunk.kind(), chunk.file(), chunk.requestId(), "screen.trs.config.permission_denied");
            return;
        }
        if (!chunk.validHeader()) {
            configUploads.remove(uuid);
            rejectUpload(player, chunk.kind(), chunk.file(), chunk.requestId(), "screen.trs.config.files.failed");
            return;
        }
        ConfigUpload upload = configUploads.get(uuid);
        if (upload != null && upload.expired()) {
            configUploads.remove(uuid);
            rejectUpload(player, upload.kind, upload.file, upload.requestId, "screen.trs.config.files.failed");
            upload = null;
        }
        if (upload == null) {
            if (chunk.offset() != 0) {
                rejectUpload(player, chunk.kind(), chunk.file(), chunk.requestId(), "screen.trs.config.files.failed");
                return;
            }
            upload = new ConfigUpload(chunk);
            configUploads.put(uuid, upload);
        }
        if (!upload.accepts(chunk)) {
            configUploads.remove(uuid);
            rejectUpload(player, upload.kind, upload.file, upload.requestId, "screen.trs.config.files.failed");
            if (upload.requestId != chunk.requestId() || upload.kind != chunk.kind() || upload.file != chunk.file()) {
                rejectUpload(player, chunk.kind(), chunk.file(), chunk.requestId(), "screen.trs.config.files.failed");
            }
            return;
        }
        System.arraycopy(chunk.data(), 0, upload.bytes, upload.offset, chunk.data().length);
        upload.offset += chunk.data().length;
        if (upload.offset != upload.total) return;
        configUploads.remove(uuid);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(upload.bytes));
        try {
            if (upload.kind == ConfigUploadChunk.FILE) {
                var request = ConfigFilePayloads.Request.CODEC.decodeMessage(buffer);
                if (request.file() != upload.file || request.requestId() != upload.requestId) {
                    throw new IllegalArgumentException("TRS configuration request metadata mismatch");
                }
                handleConfigFile(request, context);
            } else {
                var request = SaveConfigPoolPayload.STREAM_CODEC.decodeMessage(buffer);
                if (request.requestId() != upload.requestId) {
                    throw new IllegalArgumentException("TRS reward pool request metadata mismatch");
                }
                handleSaveConfigPool(request, context);
            }
        } catch (RuntimeException invalid) {
            LOGGER.warn("Invalid segmented TRS configuration upload", invalid);
            rejectUpload(player, upload.kind, upload.file, upload.requestId, "screen.trs.config.files.failed");
        } finally {
            buffer.release();
        }
    }

    public static void sendToPlayer(ServerPlayer player, Object packet) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    private record PacketContext(NetworkEvent.Context forge) {
        Player player() { return forge.getSender(); }
        CompletableFuture<Void> enqueueWork(Runnable task) { return forge.enqueueWork(task); }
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

    private static void handleOpenScreen(final OpenScreenPayload payload, final PacketContext context) {
        context.enqueueWork(() -> {
            CLIENT_PAYLOAD_BRIDGE.openScreen(payload.cards(), payload.tideValue(), payload.preserveRemaining(),
                    payload.freeObserveUses(), payload.observeDiscountUses(), payload.observeDiscountPercent(), payload.viewToken());
        }).exceptionally(throwable -> {
            LOGGER.error("Failed to handle open screen payload", throwable);
            return null;
        });
    }

    private static void handleConfigSync(final TrsConfigSyncPayload payload, final PacketContext context) {
        context.enqueueWork(() -> {
            CLIENT_PAYLOAD_BRIDGE.applyConfig(payload);
        }).exceptionally(throwable -> {
            LOGGER.error("Failed to handle config sync payload", throwable);
            return null;
        });
    }

    private static void handleUpdateCard(final UpdateCardPayload payload, final PacketContext context) {
        context.enqueueWork(() -> {
                    CLIENT_PAYLOAD_BRIDGE.updateCard(payload.cardIndex(), payload.card(), payload.tideValue(), payload.preserveRemaining(),
                            payload.freeObserveUses(), payload.observeDiscountUses(), payload.observeDiscountPercent());
                })
                .exceptionally(throwable -> {
                    LOGGER.error("Failed to handle update card payload", throwable);
                    return null;
                });
    }

    private static void handleSpinUpdate(final TidalSpinPayload payload, final PacketContext context) {
        context.enqueueWork(() -> CLIENT_PAYLOAD_BRIDGE.updateSpin(payload)).exceptionally(throwable -> {
            LOGGER.error("Failed to handle tidal spin payload", throwable);
            return null;
        });
    }

    private static void handleOpenConfigScreen(final OpenConfigScreenPayload payload, final PacketContext context) {
        context.enqueueWork(() -> CLIENT_PAYLOAD_BRIDGE.openConfigEditor(payload)).exceptionally(throwable -> {
            LOGGER.error("Failed to handle config editor payload", throwable);
            return null;
        });
    }

    private static void handleOpenHistory(final OpenHistoryPayload payload, final PacketContext context) {
        context.enqueueWork(() -> CLIENT_PAYLOAD_BRIDGE.openHistory(payload)).exceptionally(throwable -> {
            LOGGER.error("Failed to handle history payload", throwable);
            return null;
        });
    }

    private static void handleActionResult(final TidalActionResultPayload payload, final PacketContext context) {
        context.enqueueWork(() -> CLIENT_PAYLOAD_BRIDGE.showActionResult(payload)).exceptionally(throwable -> {
            LOGGER.error("Failed to handle tidal action result payload", throwable);
            return null;
        });
    }

    private static void handleHistoryAction(final HistoryActionPayload payload, final PacketContext context) {
        Player p = context.player();
        if (!(p instanceof ServerPlayer player) || payload.action() != HistoryActionPayload.OPEN) return;
        context.enqueueWork(() -> { if (isConnected(player)) openHistory(player); }).exceptionally(throwable -> {
            LOGGER.error("Failed to open recent history", throwable);
            return null;
        });
    }

    private static void handleSpinAction(final TidalSpinActionPayload payload, final PacketContext context) {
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
                NetworkHandler.sendToPlayer(player, new TidalActionResultPayload(payload.cardIndex(), TidalActionResultPayload.ACTION_COMPLETE));
            }
        }).exceptionally(throwable -> {
            LOGGER.error("Failed to handle tidal spin action", throwable);
            return null;
        });
    }

    private static void handleConfigEditorAction(final ConfigEditorActionPayload payload, final PacketContext context) {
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

    private static void handleConfigFile(ConfigFilePayloads.Request payload, PacketContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        EditableConfigFile file = EditableConfigFile.byId(payload.file());
        if (file == null || payload.requestId() <= 0) return;
        context.enqueueWork(() -> {
            if (!isConnected(player)) return;
            if (!player.hasPermissions(2)) {
                sendConfigFileError(player, payload, "screen.trs.config.permission_denied");
                return;
            }
            Path directory = FMLPaths.CONFIGDIR.get().resolve("trs");
            try {
                boolean saving = !payload.revision().isEmpty();
                var snapshot = saving
                        ? file.save(directory, payload.revision(), payload.text(), player.level().registryAccess())
                        : file.read(directory);
                if (snapshot == null) {
                    sendConfigFileError(player, payload, "screen.trs.config.conflict");
                } else if (snapshot.text().length() > EditableConfigFile.MAX_TEXT) {
                    sendConfigFileError(player, payload, "screen.trs.config.files.too_large");
                } else {
                    if (saving) TidalAdminHandler.syncReloadedConfig(player.server);
                    NetworkHandler.sendToPlayer(player, new ConfigFilePayloads.Result(payload.file(), payload.requestId(),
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
        NetworkHandler.sendToPlayer(player,
                new ConfigFilePayloads.Result(request.file(), request.requestId(), "", "", "", error));
    }

    private static void handleSaveConfigPool(final SaveConfigPoolPayload payload, final PacketContext context) {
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
    private static void handleCloseScreen(final CloseScreenPayload payload, final PacketContext context) {
        context.enqueueWork(() -> {
            CLIENT_PAYLOAD_BRIDGE.closeScreen();
        }).exceptionally(throwable -> {
            LOGGER.error("Failed to handle close screen payload", throwable);
            return null;
        });
    }

    private static void handleInteract(final InteractCardPayload payload, final PacketContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !isConnected(player)) return;
        try {
            handleInteractRequest(player, payload);
        } finally {
            if (payload.action() != InteractCardPayload.ACTION_CLOSE && isConnected(player)) {
                NetworkHandler.sendToPlayer(player, new TidalActionResultPayload(payload.cardIndex(), TidalActionResultPayload.ACTION_COMPLETE));
            }
        }
    }

    private record CardView(long token, long lastRequest) {
        boolean accepts(InteractCardPayload payload) {
            return token == payload.viewToken() && payload.requestId() > lastRequest;
        }
    }

    private static boolean isConnected(ServerPlayer player) {
        return player.connection != null && !player.hasDisconnected()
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
            CompoundTag tag = itemStackToTag(c.revealedItem, player.level().registryAccess());
            list.add(new CardPayload(c.state.ordinal(), c.previewLevel, c.revealedLevel, tag,
                    c.rewardType, c.rewardTarget, c.rewardDuration, c.rewardAmplifier, c.rewardValue,
                    c.revealedCount, c.buyPrice, c.spinResult, c.randomLevel, c.preserved, encodedRedeemCurrency(c)));
        }
        sendConfigSync(player);
        long viewToken = java.util.concurrent.ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        cardViews.put(player.getUUID(), new CardView(viewToken, 0));
        NetworkHandler.sendToPlayer(player, new OpenScreenPayload(list, data.tideValue, preserveRemaining(data),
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
        CompoundTag tag = itemStackToTag(card.revealedItem, player.level().registryAccess());
        CardPayload payload = new CardPayload(card.state.ordinal(), card.previewLevel, card.revealedLevel, tag,
                card.rewardType, card.rewardTarget, card.rewardDuration, card.rewardAmplifier, card.rewardValue,
                card.revealedCount, card.buyPrice, card.spinResult, card.randomLevel, card.preserved, encodedRedeemCurrency(card));
        NetworkHandler.sendToPlayer(player, new UpdateCardPayload(index, payload, data.tideValue, preserveRemaining(data),
                data.freeObserveUses, data.observeDiscountUses, data.observeDiscountPercent));
    }

    static int preserveRemaining(PlayerTidalData data) {
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, (long) TrsSetConfig.getPreserveLimitPerRefresh() + data.bonusPreserveUses - data.preserveUses));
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
        configUploads.remove(id);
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
            configUploads.remove(replacement.getUUID());
            actionBarQueues.remove(replacement.getUUID());
            PlayerTidalData cached = runtimeData.get(replacement.getUUID());
            if (cached != null) savePlayerData(replacement, cached);
        }
    }

    public static void onServerStopping(ServerStoppingEvent event) {
        configUploads.clear();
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
        configUploads.clear();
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
            newData = PlayerTidalData.fromTag(tag, player.level().registryAccess());
        } else {
            newData = new PlayerTidalData();
        }
        newData.ensureCardCount(TrsSetConfig.getTotalCardCount());
        runtimeData.put(uuid, newData);
        return newData;
    }

    public static void savePlayerData(ServerPlayer player, PlayerTidalData data) {
        CompoundTag tag = new CompoundTag();
        data.toTag(tag, player.level().registryAccess());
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
                    itemStackToTag(result.primary(), player.level().registryAccess()), result.primary().getCount(),
                    itemStackToTag(result.secondary(), player.level().registryAccess()), result.secondary().getCount(),
                    result.detailA(), result.detailB(), result.rewardType()));
        }
        NetworkHandler.sendToPlayer(player, new OpenHistoryPayload(entries));
    }

    static boolean playerHasObservationCard(ServerPlayer player) {
        return PlayerInventoryAccess.hasObservationCard(player);
    }

    static void sendConfigSync(ServerPlayer player) {
        TrsConfigSyncPayload snapshot = TrsConfigSyncPayload.fromServerConfig();
        if (snapshot.revision().equals(sentConfigVersions.get(player.getUUID()))) return;
        NetworkHandler.sendToPlayer(player, snapshot);
        sentConfigVersions.put(player.getUUID(), snapshot.revision());
    }

    private static CompoundTag itemStackToTag(ItemStack stack, HolderLookup.Provider registries) {
        if (stack == null || stack.isEmpty()) {
            return new CompoundTag();
        }
        ItemStack displayPrototype = stack.copy();
        displayPrototype.setCount(1);
        return displayPrototype.save(new CompoundTag());
    }

    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide()) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        tickActionBar(player);
        ConfigUpload upload = configUploads.get(player.getUUID());
        if (upload != null && (upload.expired() || !player.hasPermissions(2))) {
            configUploads.remove(player.getUUID());
            rejectUpload(player, upload.kind, upload.file, upload.requestId, player.hasPermissions(2)
                    ? "screen.trs.config.files.failed" : "screen.trs.config.permission_denied");
        }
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
            NetworkHandler.sendToPlayer(player, new CloseScreenPayload());
        }
    }

}
