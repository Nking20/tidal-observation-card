package com.trs.network;

import com.mojang.logging.LogUtils;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.trs.config.ConfigJson5;
import com.trs.config.TidalLevelsConfig;
import com.trs.config.TidalPoolsConfig;
import com.trs.config.TidalSpinConfig;
import com.trs.config.TrsSetConfig;
import com.trs.config.ConfigFingerprint;
import com.trs.data.CardData;
import com.trs.data.PlayerTidalData;
import com.trs.data.TidalAnalytics;
import com.trs.data.TidalManager;
import com.trs.reward.RewardTypes;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.commands.Commands;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import static com.trs.network.NetworkHandler.getOrCreateData;
import static com.trs.network.NetworkHandler.savePlayerData;
import static com.trs.network.NetworkHandler.sendConfigSync;
import static com.trs.network.NetworkHandler.invalidateCardView;

/** Administrative commands, configuration validation, editing and reload. */
final class TidalAdminHandler {
    private TidalAdminHandler() {}

    private static final Logger LOGGER = LogUtils.getLogger();

    static void onRegisterCommands(RegisterCommandsEvent event) {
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
                        .then(Commands.literal("reconcile_payment")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.argument("target", EntityArgument.player())
                                        .executes(ctx -> reconcilePayment(ctx.getSource(), EntityArgument.getPlayer(ctx, "target"), null))
                                        .then(Commands.literal("applied").executes(ctx ->
                                                reconcilePayment(ctx.getSource(), EntityArgument.getPlayer(ctx, "target"), true)))
                                        .then(Commands.literal("not_applied").executes(ctx ->
                                                reconcilePayment(ctx.getSource(), EntityArgument.getPlayer(ctx, "target"), false)))))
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

    private static int reconcilePayment(net.minecraft.commands.CommandSourceStack source, ServerPlayer player, Boolean applied) {
        PlayerTidalData data = getOrCreateData(player);
        var transfer = data.externalTransfer();
        if (transfer == null) {
            source.sendFailure(Component.translatable("command.trs.reconcile.none", player.getDisplayName()));
            return 0;
        }
        if (applied == null) {
            source.sendSuccess(() -> Component.translatable("command.trs.reconcile.status",
                    player.getDisplayName(), transfer.amount(), transfer.currency().currencyId().toString(),
                    Component.translatable(transfer.debit() ? "command.trs.reconcile.debit" : "command.trs.reconcile.credit")), false);
        } else {
            com.trs.data.TidalPayments.reconcile(player, data, applied);
            source.sendSuccess(() -> Component.translatable("command.trs.reconcile.done", player.getDisplayName()), true);
        }
        return 1;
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

    static void handleConfigEditorActionRequest(ServerPlayer player, ConfigEditorActionPayload payload) {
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

    static void handleSaveConfigPoolRequest(ServerPlayer player, SaveConfigPoolPayload payload) {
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

    static void sendSaveFailure(ServerPlayer player, long requestId, String status) {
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
        if (source.getEntity() == player) {
            NetworkHandler.showActionBar(player, Component.translatable("message.trs.refresh.forced"));
        } else {
            source.sendSuccess(() -> Component.translatable("command.trs.refresh_success", player.getGameProfile().getName()), false);
            if (TrsSetConfig.enableForcedRefreshMessage()
                    && (TrsSetConfig.broadcastWithoutCard() || NetworkHandler.playerHasObservationCard(player))) {
                NetworkHandler.showActionBar(player, Component.translatable("message.trs.refresh.forced"));
            }
        }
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

    static void loadServerConfigs(net.minecraft.server.MinecraftServer server) {
        Path configDir = FMLPaths.CONFIGDIR.get().resolve("trs");
        try {
            Files.createDirectories(configDir);
            Path levelsPath = ConfigJson5.configPath(configDir, "tidal_levels");
            Path poolsPath = ConfigJson5.configPath(configDir, "tidal_pools");
            Path setPath = ConfigJson5.configPath(configDir, "trsset");
            Path spinPath = ConfigJson5.configPath(configDir, "tidal_spin");
            Runnable levels = TidalLevelsConfig.prepareServerReload(levelsPath, server.registryAccess());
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


    static void syncReloadedConfig(net.minecraft.server.MinecraftServer server) {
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
}
