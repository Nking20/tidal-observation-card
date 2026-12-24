package com.trs.client;

import com.trs.network.ConfigEditorActionPayload;
import com.trs.network.ConfigPoolSaveResultPayload;
import com.trs.config.TidalPoolsConfig;
import net.minecraft.client.Minecraft;
import com.trs.network.OpenConfigScreenPayload;
import com.trs.network.SaveConfigPoolPayload;
import com.trs.reward.RewardTypes;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;
import java.util.IdentityHashMap;

public final class TidalConfigScreen extends Screen {
    private static final int DESIGN_W = 416;
    private static final int DESIGN_H = 248;
    private static final int MARGIN_X = 8;
    private static final int MARGIN_Y = 8;
    private static final int LIST_X = 12;
    private static final int LIST_Y = 59;
    private static final int LIST_W = 179;
    private static final int ROW_H = 24;
    private static final int ROW_CONTENT_H = 22;
    private static final int VISIBLE_ROWS = 6;
    private static final int FORM_X = 209;
    private static final int COLUMN_STEP = 66;
    private static final int PICKER_X = 37;
    private static final int PICKER_Y = 16;
    private static final int PICKER_W = 342;
    private static final int PICKER_H = 216;
    private static final int PICKER_LIST_X = PICKER_X + 12;
    private static final int PICKER_LIST_Y = PICKER_Y + 61;
    private static final int PICKER_LIST_W = PICKER_W - 28;
    private static final int PICKER_ROWS = 6;
    private static final int PICKER_ROW_H = 21;
    private static final int TEXT = 0xFF383838;
    private static final int MUTED = 0xFF505050;
    private static final int WARNING = 0xFF873329;

    private final List<DraftEntry> entries = new ArrayList<>();
    private final List<OpenConfigScreenPayload.InventoryItemPayload> inventoryItems;
    private int level;
    private int selectedPosition;
    private int listScroll;
    private final ReleaseClick<net.minecraft.client.gui.components.AbstractButton> buttonClick = new ReleaseClick<>();
    private final ReleaseClick<Integer> rowClick = new ReleaseClick<>();
    private final EditorScrollbar listBar = new EditorScrollbar(LIST_X + LIST_W + 4, LIST_Y, VISIBLE_ROWS * ROW_H - 2, VISIBLE_ROWS);
    private final EditorScrollbar pickerBar = new EditorScrollbar(PICKER_LIST_X + PICKER_LIST_W + 4, PICKER_LIST_Y,
            PICKER_ROWS * PICKER_ROW_H - 1, PICKER_ROWS);
    private String status;
    private final EditorSaveState saveState;
    private final Map<DraftEntry, EntryDisplay> displayCache = new IdentityHashMap<>();
    private final Map<Integer, String> probabilityCache = new HashMap<>();
    private String cachedEntryQuery;
    private List<Integer> cachedEntryResults = List.of();
    private long cachedTotalWeight = -1L;
    private boolean deleteConfirm;
    private boolean reloadConfirm;
    private boolean pickerOpen;
    private PickerMode pickerMode = PickerMode.INVENTORY;
    private int pickerScroll;
    private String cachedPickerQuery = "";
    private PickerMode cachedPickerMode;
    private List<PickerEntry> cachedPickerResults = List.of();

    private float layoutScale = 1.0F;
    private int originX;
    private int originY;
    private EditBox searchBox;
    private EditBox selectorBox;
    private EditBox weightBox;
    private EditBox countMinBox;
    private EditBox countMaxBox;
    private EditBox priceMinBox;
    private EditBox priceMaxBox;
    private EditBox rewardValueBox;
    private EditBox pickerSearchBox;
    private Button rewardTypeButton;
    private Button selectorTypeButton;

    public TidalConfigScreen(OpenConfigScreenPayload payload) {
        super(Component.translatable("screen.trs.config.title"));
        level = payload.level();
        saveState = new EditorSaveState(payload.revision());
        inventoryItems = new ArrayList<>(payload.inventoryItems());
        status = payload.status();
        for (OpenConfigScreenPayload.EntryPayload entry : payload.entries()) {
            entries.add(DraftEntry.from(entry));
        }
        selectedPosition = findEntryPosition(payload.selectedEntryIndex());
        if (selectedPosition < 0 && !entries.isEmpty()) selectedPosition = 0;
        listScroll = clampScroll(payload.scrollOffset());
    }

    @Override
    protected void init() {
        computeLayout();
        rebuildWidgets();
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    private void computeLayout() {
        float availableWidth = Math.max(1, width - MARGIN_X * 2);
        float availableHeight = Math.max(1, height - MARGIN_Y * 2);
        layoutScale = Math.max(0.1F, Math.min(1.0F, Math.min(availableWidth / DESIGN_W, availableHeight / DESIGN_H)));
        int scaledWidth = Math.round(DESIGN_W * layoutScale);
        int scaledHeight = Math.round(DESIGN_H * layoutScale);
        originX = Math.max(MARGIN_X, (width - scaledWidth) / 2);
        originY = Math.max(MARGIN_Y, (height - scaledHeight) / 2);
    }

    @Override
    protected void rebuildWidgets() {
        computeLayout();
        clearWidgets();
        buttonClick.cancel();
        rowClick.cancel();
        listBar.release();
        pickerBar.release();
        if (pickerOpen) {
            buildPickerWidgets();
            return;
        }
        searchBox = editBox(LIST_X, 34, LIST_W, "");
        searchBox.setHint(Component.translatable("screen.trs.config.search_entries"));
        searchBox.setResponder(ignored -> {
            listScroll = 0;
        });
        addRenderableWidget(searchBox);
        addRenderableWidget(Button.builder(Component.translatable("screen.trs.config.files.title"), button -> {
            storeForm();
            if (saveState.isDirty()) {
                status = "screen.trs.config.unsaved_close";
            } else {
                minecraft.setScreen(new TidalSettingsScreen(this));
            }
        }).bounds(sx(130), sy(7), sw(72), sh(19)).build());

        for (int i = 1; i <= 5; i++) {
            int targetLevel = i;
            Button levelButton = Button.builder(Component.literal(roman(i)), button -> switchLevel(targetLevel))
                    .bounds(sx(FORM_X + 66 + (i - 1) * 26), sy(7), sw(24), sh(19)).build();
            levelButton.active = i != level;
            addRenderableWidget(levelButton);
        }

        DraftEntry selected = selectedEntry();
        String rewardType = selected == null ? RewardTypes.ITEM : selected.rewardType;
        rewardTypeButton = Button.builder(Component.translatable("screen.trs.config.reward_type." + rewardType), button -> {
            DraftEntry current = selectedEntry();
            if (current == null) return;
            storeForm();
            int index = RewardTypes.EDITOR_TYPES.indexOf(current.rewardType);
            current.rewardType = RewardTypes.EDITOR_TYPES.get((Math.max(0, index) + 1) % RewardTypes.EDITOR_TYPES.size());
            current.selectorType = "id";
            current.selectorValue = defaultTarget(current.rewardType);
            current.rewardValue = RewardTypes.EFFECT.equals(current.rewardType) ? "1" : "0";
            current.componentsJson = "";
            current.customDataJson = "";
            markDirty();
            rebuildWidgetsKeepingSearch();
        }).bounds(sx(FORM_X), sy(34), sw(96), sh(20)).build();
        rewardTypeButton.active = selected != null;
        addRenderableWidget(rewardTypeButton);

        Component selectorButtonText = selected == null ? Component.empty() : selectorModeText(selected);
        selectorTypeButton = Button.builder(selectorButtonText, button -> {
            DraftEntry current = selectedEntry();
            if (current == null) return;
            storeForm();
            if (RewardTypes.ITEM.equals(current.rewardType)) {
                current.selectorType = "tag".equals(current.selectorType) ? "id" : "tag";
                current.componentsJson = "";
                current.customDataJson = "";
            } else if (RewardTypes.MODIFIER.equals(current.rewardType)) {
                int index = RewardTypes.MODIFIERS.indexOf(current.selectorValue);
                current.selectorValue = RewardTypes.MODIFIERS.get((Math.max(0, index) + 1) % RewardTypes.MODIFIERS.size());
                current.rewardValue = RewardTypes.OBSERVE_DISCOUNT.equals(current.selectorValue) ? "50" : "0";
            }
            markDirty();
            rebuildWidgetsKeepingSearch();
        }).bounds(sx(FORM_X + 100), sy(34), sw(95), sh(20)).build();
        selectorTypeButton.active = selected != null && (RewardTypes.ITEM.equals(rewardType) || RewardTypes.MODIFIER.equals(rewardType));
        addRenderableWidget(selectorTypeButton);

        selectorBox = editBox(FORM_X, 69, 195, selected == null ? "" : selected.selectorValue);
        weightBox = editBox(FORM_X, 103, 62, selected == null ? "1" : selected.weight);
        countMinBox = editBox(FORM_X + COLUMN_STEP, 103, 62, selected == null ? "1" : selected.countMin);
        countMaxBox = editBox(FORM_X + COLUMN_STEP * 2, 103, 62, selected == null ? "1" : selected.countMax);
        priceMinBox = editBox(FORM_X, 137, 62, selected == null ? "1" : selected.priceMin);
        priceMaxBox = editBox(FORM_X + COLUMN_STEP, 137, 62, selected == null ? "1" : selected.priceMax);
        rewardValueBox = editBox(FORM_X + COLUMN_STEP * 2, 137, 62, selected == null ? "0" : selected.rewardValue);
        addRenderableWidget(selectorBox);
        addRenderableWidget(weightBox);
        addRenderableWidget(countMinBox);
        addRenderableWidget(countMaxBox);
        addRenderableWidget(priceMinBox);
        addRenderableWidget(priceMaxBox);
        addRenderableWidget(rewardValueBox);
        boolean targetEditable = selected != null && !RewardTypes.EXPERIENCE.equals(rewardType)
                && !RewardTypes.TIDE.equals(rewardType) && !RewardTypes.MODIFIER.equals(rewardType);
        selectorBox.active = targetEditable;
        rewardValueBox.active = selected != null && (RewardTypes.EFFECT.equals(rewardType) || RewardTypes.MODIFIER.equals(rewardType));
        selectorBox.setResponder(ignored -> markDirtyFromTyping());
        weightBox.setResponder(ignored -> markDirtyFromTyping());
        countMinBox.setResponder(ignored -> markDirtyFromTyping());
        countMaxBox.setResponder(ignored -> markDirtyFromTyping());
        priceMinBox.setResponder(ignored -> markDirtyFromTyping());
        priceMaxBox.setResponder(ignored -> markDirtyFromTyping());
        rewardValueBox.setResponder(ignored -> markDirtyFromTyping());

        Button choose = Button.builder(Component.translatable("screen.trs.config.choose_item"), button -> openPicker())
                .bounds(sx(FORM_X), sy(163), sw(124), sh(20)).build();
        choose.active = selected != null && RewardTypes.ITEM.equals(rewardType);
        addRenderableWidget(choose);

        addRenderableWidget(Button.builder(Component.translatable("screen.trs.config.add_blank"), button -> addBlank())
                .bounds(sx(LIST_X), sy(213), sw(47), sh(20)).build());
        Button copy = Button.builder(Component.translatable("screen.trs.config.copy"), button -> copySelected())
                .bounds(sx(LIST_X + 50), sy(213), sw(36), sh(20)).build();
        copy.active = selected != null;
        addRenderableWidget(copy);
        Button delete = Button.builder(Component.translatable(deleteConfirm ? "screen.trs.config.confirm_delete" : "screen.trs.config.delete"), button -> deleteSelected())
                .bounds(sx(LIST_X + 89), sy(213), sw(103), sh(20)).build();
        delete.active = selected != null && entries.size() > 1;
        addRenderableWidget(delete);

        addRenderableWidget(Button.builder(Component.translatable(reloadConfirm ? "screen.trs.config.confirm_reload" : "screen.trs.config.reload"), button -> reload())
                .bounds(sx(FORM_X), sy(213), sw(79), sh(20)).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.trs.config.save_pool"), button -> savePool())
                .bounds(sx(FORM_X + 82), sy(213), sw(69), sh(20)).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.trs.config.close"), button -> onClose())
                .bounds(sx(FORM_X + 154), sy(213), sw(41), sh(20)).build());

    }

    private void buildPickerWidgets() {
        pickerSearchBox = editBox(PICKER_LIST_X, PICKER_Y + 37, PICKER_LIST_W, "");
        pickerSearchBox.setHint(Component.translatable("screen.trs.config.search_items"));
        pickerSearchBox.setResponder(ignored -> {
            pickerScroll = 0;
            invalidatePickerCache();
        });
        addRenderableWidget(pickerSearchBox);
        Button inventory = Button.builder(Component.translatable("screen.trs.config.picker_inventory"), button -> setPickerMode(PickerMode.INVENTORY))
                .bounds(sx(PICKER_LIST_X), sy(PICKER_Y + 15), sw(94), sh(19)).build();
        inventory.active = pickerMode != PickerMode.INVENTORY;
        addRenderableWidget(inventory);
        Button registry = Button.builder(Component.translatable("screen.trs.config.picker_registry"), button -> setPickerMode(PickerMode.REGISTRY))
                .bounds(sx(PICKER_LIST_X + 99), sy(PICKER_Y + 15), sw(76), sh(19)).build();
        registry.active = pickerMode != PickerMode.REGISTRY;
        addRenderableWidget(registry);
        addRenderableWidget(Button.builder(Component.translatable("screen.trs.config.close"), button -> closePicker())
                .bounds(sx(PICKER_X + PICKER_W - 67), sy(PICKER_Y + PICKER_H - 24), sw(55), sh(18)).build());
    }

    private EditBox editBox(int x, int y, int w, String value) {
        EditBox box = new EditBox(font, sx(x), sy(y), sw(w), sh(20), Component.empty());
        box.setMaxLength(512);
        box.setValue(value == null ? "" : value);
        return box;
    }

    private void switchLevel(int targetLevel) {
        storeForm();
        if (saveState.isDirty()) {
            status = "screen.trs.config.unsaved_level";
            return;
        }
        PacketDistributor.sendToServer(oldAction(ConfigEditorActionPayload.ACTION_SELECT_LEVEL, targetLevel));
    }

    private void addBlank() {
        storeForm();
        entries.add(new DraftEntry(-1, RewardTypes.ITEM, "id", "minecraft:diamond", "0",
                "1", "1", "1", "1", "1", "", ""));
        selectedPosition = entries.size() - 1;
        listScroll = Math.max(0, entries.size() - VISIBLE_ROWS);
        markDirty();
        rebuildWidgets();
    }

    private void copySelected() {
        storeForm();
        DraftEntry selected = selectedEntry();
        if (selected == null) return;
        entries.add(selected.copy());
        selectedPosition = entries.size() - 1;
        listScroll = Math.max(0, entries.size() - VISIBLE_ROWS);
        markDirty();
        rebuildWidgets();
    }

    private void deleteSelected() {
        storeForm();
        if (!deleteConfirm) {
            deleteConfirm = true;
            reloadConfirm = false;
            rebuildWidgetsKeepingSearch();
            return;
        }
        if (entries.size() <= 1 || selectedPosition < 0) return;
        entries.remove(selectedPosition);
        selectedPosition = Math.min(selectedPosition, entries.size() - 1);
        listScroll = clampScroll(listScroll);
        deleteConfirm = false;
        markDirty();
        rebuildWidgets();
    }

    private void reload() {
        storeForm();
        if (saveState.isDirty() && !reloadConfirm) {
            reloadConfirm = true;
            deleteConfirm = false;
            status = "screen.trs.config.reload_warning";
            rebuildWidgetsKeepingSearch();
            return;
        }
        PacketDistributor.sendToServer(oldAction(ConfigEditorActionPayload.ACTION_RELOAD, level));
    }

    private void savePool() {
        if (saveState.isPending()) return;
        storeForm();
        if (entries.isEmpty() || entries.size() > 4096) {
            status = "screen.trs.config.error.pool_limit";
            return;
        }
        List<SaveConfigPoolPayload.EntryPayload> payloadEntries = new ArrayList<>(entries.size());
        for (int i = 0; i < entries.size(); i++) {
            DraftEntry entry = entries.get(i);
            ParsedEntry parsed = parseAndValidate(entry);
            if (parsed.error != null) {
                selectedPosition = i;
                listScroll = Math.max(0, Math.min(i, Math.max(0, entries.size() - VISIBLE_ROWS)));
                status = parsed.error;
                rebuildWidgets();
                return;
            }
            payloadEntries.add(new SaveConfigPoolPayload.EntryPayload(
                    entry.originalIndex, entry.rewardType, entry.selectorType,
                    normalizeRewardTarget(entry), parsed.rewardValue,
                    parsed.weight, parsed.countMin, parsed.countMax, parsed.priceMin, parsed.priceMax,
                    entry.componentsJson, entry.customDataJson
            ));
        }
        EditorSaveState.Attempt attempt = saveState.beginSave();
        PacketDistributor.sendToServer(new SaveConfigPoolPayload(level, payloadEntries, selectedPosition, attempt.id(), attempt.revision()));
        status = "screen.trs.config.saving";
        rebuildWidgetsKeepingSearch();
    }

    private ParsedEntry parseAndValidate(DraftEntry entry) {
        String rewardType = RewardTypes.normalizeType(entry.rewardType);
        String selector = normalizeRewardTarget(entry);
        if (RewardTypes.ITEM.equals(rewardType)) {
            if (!"id".equals(entry.selectorType) && !"tag".equals(entry.selectorType)) return ParsedEntry.error("screen.trs.config.error.type_invalid");
            ResourceLocation id = ResourceLocation.tryParse(selector);
            if (id == null) return ParsedEntry.error("screen.trs.config.error.selector_invalid");
            if ("id".equals(entry.selectorType) && itemStack(selector).isEmpty()) return ParsedEntry.error("screen.trs.config.error.item_missing");
        } else if (RewardTypes.EFFECT.equals(rewardType)) {
            ResourceLocation id = ResourceLocation.tryParse(selector);
            if (id == null || !BuiltInRegistries.MOB_EFFECT.containsKey(id)) return ParsedEntry.error("screen.trs.config.error.effect_invalid");
        } else if (RewardTypes.CURRENCY.equals(rewardType)) {
            if (RewardTypes.parseCurrencyTarget(selector) == null) return ParsedEntry.error("screen.trs.config.error.currency_invalid");
        } else if (RewardTypes.MODIFIER.equals(rewardType) && !RewardTypes.isKnownModifier(selector)) {
            return ParsedEntry.error("screen.trs.config.error.modifier_invalid");
        }
        Integer weight = parseInt(entry.weight);
        Integer countMin = parseInt(entry.countMin);
        Integer countMax = parseInt(entry.countMax);
        Integer priceMin = parseInt(entry.priceMin);
        Integer priceMax = parseInt(entry.priceMax);
        Integer rewardValue = parseInt(entry.rewardValue);
        if (weight == null) return ParsedEntry.error("screen.trs.config.error.weight_integer");
        if (countMin == null) return ParsedEntry.error("screen.trs.config.error.count_min_integer");
        if (countMax == null) return ParsedEntry.error("screen.trs.config.error.count_max_integer");
        if (priceMin == null) return ParsedEntry.error("screen.trs.config.error.price_min_integer");
        if (priceMax == null) return ParsedEntry.error("screen.trs.config.error.price_max_integer");
        if (rewardValue == null) return ParsedEntry.error("screen.trs.config.error.value_integer");
        if (weight > TidalPoolsConfig.MAX_WEIGHT) return ParsedEntry.error("screen.trs.config.error.weight_limit");
        if (countMax > TidalPoolsConfig.MAX_COUNT) return ParsedEntry.error("screen.trs.config.error.count_limit");
        if (priceMax > TidalPoolsConfig.MAX_PRICE) return ParsedEntry.error("screen.trs.config.error.price_limit");
        if (weight < 1) return ParsedEntry.error("screen.trs.config.error.weight_positive");
        if (countMin < 1 || countMax < 1) return ParsedEntry.error("screen.trs.config.error.count_positive");
        if (countMin > countMax) return ParsedEntry.error("screen.trs.config.error.count_order");
        if (priceMin < 1 || priceMax < 1) return ParsedEntry.error("screen.trs.config.error.price_positive");
        if (priceMin > priceMax) return ParsedEntry.error("screen.trs.config.error.price_order");
        if (RewardTypes.EFFECT.equals(rewardType) && (rewardValue < 1 || rewardValue > 256)) return ParsedEntry.error("screen.trs.config.error.effect_level");
        if (RewardTypes.MODIFIER.equals(rewardType) && RewardTypes.OBSERVE_DISCOUNT.equals(selector)
                && (rewardValue < 1 || rewardValue > 100)) return ParsedEntry.error("screen.trs.config.error.discount_value");
        if (rewardValue < 0) return ParsedEntry.error("screen.trs.config.error.value_positive");
        return new ParsedEntry(weight, countMin, countMax, priceMin, priceMax, rewardValue, null);
    }

    private void openPicker() {
        storeForm();
        if (selectedEntry() == null || !RewardTypes.ITEM.equals(selectedEntry().rewardType)
                || !"id".equals(selectedEntry().selectorType)) {
            status = "screen.trs.config.picker_id_only";
            return;
        }
        pickerOpen = true;
        pickerScroll = 0;
        invalidatePickerCache();
        rebuildWidgets();
    }

    private void closePicker() {
        pickerOpen = false;
        rebuildWidgets();
    }

    private void setPickerMode(PickerMode mode) {
        pickerMode = mode;
        pickerScroll = 0;
        invalidatePickerCache();
        rebuildWidgets();
    }

    private List<PickerEntry> pickerResults() {
        String query = pickerSearchBox == null ? "" : pickerSearchBox.getValue().trim().toLowerCase(Locale.ROOT);
        if (cachedPickerMode == pickerMode && cachedPickerQuery.equals(query)) return cachedPickerResults;
        List<PickerEntry> results = new ArrayList<>();
        if (pickerMode == PickerMode.INVENTORY) {
            for (OpenConfigScreenPayload.InventoryItemPayload item : inventoryItems) {
                if (item.itemId().isBlank()) continue;
                PickerEntry result = new PickerEntry(item.itemId(), item.displayName(), item.count(), item.componentsJson(), item.customDataJson());
                if (matches(result, query)) results.add(result);
            }
        } else {
            for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
                ItemStack stack = itemStack(id.toString());
                if (stack.isEmpty()) continue;
                PickerEntry result = new PickerEntry(id.toString(), stack.getHoverName().getString(), 1, "", "");
                if (matches(result, query)) results.add(result);
            }
        }
        results.sort(Comparator.comparing(PickerEntry::name, String.CASE_INSENSITIVE_ORDER).thenComparing(PickerEntry::id));
        cachedPickerMode = pickerMode;
        cachedPickerQuery = query;
        cachedPickerResults = results;
        pickerScroll = Math.max(0, Math.min(pickerScroll, Math.max(0, results.size() - PICKER_ROWS)));
        return results;
    }

    private static boolean matches(PickerEntry entry, String query) {
        return query.isBlank() || entry.id.toLowerCase(Locale.ROOT).contains(query) || entry.name.toLowerCase(Locale.ROOT).contains(query);
    }

    private void choosePickerEntry(PickerEntry picked) {
        DraftEntry selected = selectedEntry();
        if (selected == null) return;
        selected.selectorType = "id";
        selected.selectorValue = picked.id;
        selected.componentsJson = picked.componentsJson;
        selected.customDataJson = picked.customDataJson;
        markDirty();
        closePicker();
    }

    private void invalidatePickerCache() {
        cachedPickerMode = null;
        cachedPickerQuery = "";
        cachedPickerResults = List.of();
    }

    private void storeForm() {
        DraftEntry selected = selectedEntry();
        if (selected == null || selectorBox == null) return;
        String before = selected.fingerprint();
        String selectorValue = selectorBox.getValue();
        if (!selected.selectorValue.equals(selectorValue)) {
            selected.componentsJson = "";
            selected.customDataJson = "";
        }
        selected.selectorValue = selectorValue;
        selected.weight = weightBox.getValue();
        selected.countMin = countMinBox.getValue();
        selected.countMax = countMaxBox.getValue();
        selected.priceMin = priceMinBox.getValue();
        selected.priceMax = priceMaxBox.getValue();
        selected.rewardValue = rewardValueBox.getValue();
        if (!before.equals(selected.fingerprint())) markDirty();
    }

    private void markDirty() {
        saveState.markDirty();
        invalidateEntryCache();
        status = "";
        deleteConfirm = false;
        reloadConfirm = false;
    }

    private void markDirtyFromTyping() { storeForm(); }

    private void invalidateEntryCache() {
        cachedEntryQuery = null;
        cachedTotalWeight = -1L;
        probabilityCache.clear();
        DraftEntry selected = selectedEntry();
        if (selected != null) displayCache.remove(selected);
    }

    private void selectPosition(int position) {
        if (position == selectedPosition) return;
        storeForm();
        selectedPosition = position;
        deleteConfirm = false;
        reloadConfirm = false;
        rebuildWidgetsKeepingSearch();
    }

    private void rebuildWidgetsKeepingSearch() {
        String query = searchBox == null ? "" : searchBox.getValue();
        int previousScroll = listScroll;
        rebuildWidgets();
        if (searchBox != null) searchBox.setValue(query);
        listScroll = clampScroll(previousScroll);
    }

    private List<Integer> filteredPositions() {
        String query = searchBox == null ? "" : searchBox.getValue().trim().toLowerCase(Locale.ROOT);
        if (query.equals(cachedEntryQuery)) return cachedEntryResults;
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            if (query.isBlank() || display(entries.get(i)).search().contains(query)) result.add(i);
        }
        cachedEntryQuery = query;
        cachedEntryResults = List.copyOf(result);
        return cachedEntryResults;
    }

    private EntryDisplay display(DraftEntry entry) {
        return displayCache.computeIfAbsent(entry, value -> {
            ItemStack icon = rewardIcon(value);
            String target = normalizeRewardTarget(value);
            String name = RewardTypes.ITEM.equals(value.rewardType) && "tag".equals(value.selectorType)
                    ? "#" + target : icon.isEmpty() ? target : icon.getHoverName().getString();
            String description = rewardDescription(value);
            return new EntryDisplay(icon, name, description,
                    (value.rewardType + " " + target + " " + name).toLowerCase(Locale.ROOT));
        });
    }

    private long totalWeight() {
        if (cachedTotalWeight < 0L) {
            cachedTotalWeight = entries.stream().mapToLong(entry -> Math.max(0, parseIntOr(entry.weight, 0))).sum();
        }
        return cachedTotalWeight;
    }

    private String probability(DraftEntry entry) {
        int weight = Math.max(0, parseIntOr(entry.weight, 0));
        return probabilityCache.computeIfAbsent(weight, value -> totalWeight() == 0L ? "-"
                : String.format(Locale.ROOT, "%.1f%%", value * 100.0D / totalWeight()));
    }

    public void receiveSaveResult(ConfigPoolSaveResultPayload result) {
        String revision = result.success() ? result.snapshot().revision() : "";
        if (!saveState.complete(result.requestId(), result.success(), revision)) return;
        if (result.success()) {
            OpenConfigScreenPayload snapshot = result.snapshot();
            entries.clear();
            snapshot.entries().forEach(entry -> entries.add(DraftEntry.from(entry)));
            inventoryItems.clear();
            inventoryItems.addAll(snapshot.inventoryItems());
            selectedPosition = findEntryPosition(snapshot.selectedEntryIndex());
            listScroll = clampScroll(snapshot.scrollOffset());
            displayCache.clear();
            invalidateEntryCache();
        }
        status = result.status();
        rebuildWidgetsKeepingSearch();
    }

    @Override
    public void resize(Minecraft minecraft, int width, int height) {
        storeForm();
        super.resize(minecraft, width, height);
    }

    private record EntryDisplay(ItemStack icon, String name, String description, String search) {}

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        computeLayout();
        graphics.fill(0, 0, width, height, 0x88000000);
        graphics.pose().pushPose();
        graphics.pose().translate(originX, originY, 0);
        graphics.pose().scale(layoutScale, layoutScale, 1);
        if (pickerOpen) renderPicker(graphics, lx(mouseX), ly(mouseY));
        else renderEditor(graphics, lx(mouseX), ly(mouseY));
        graphics.pose().popPose();
        super.render(graphics, mouseX, mouseY, partialTick);
        var button = ReleaseClick.buttonAt(children(), mouseX, mouseY);
        if (buttonClick.isPressed(button)) ReleaseClick.drawPressed(graphics, button);
        renderTooltip(graphics, mouseX, mouseY);
    }

    private void renderEditor(GuiGraphics graphics, int mouseX, int mouseY) {
        panel(graphics, 0, 0, DESIGN_W, DESIGN_H);
        drawText(graphics, title.getString(), LIST_X, 11, 114, TEXT);
        drawText(graphics, Component.translatable("screen.trs.config.entries", entries.size()).getString(), LIST_X, 23, 100, MUTED);
        drawText(graphics, Component.translatable("screen.trs.config.level", roman(level)).getString(), FORM_X, 12, 64, TEXT);
        if (saveState.isDirty()) {
            drawText(graphics, Component.translatable("screen.trs.config.unsaved").getString(), LIST_X + 106, 23, 88, WARNING);
        }

        recess(graphics, LIST_X - 1, LIST_Y - 1, LIST_W + 2, VISIBLE_ROWS * ROW_H + 1);
        List<Integer> filtered = filteredPositions();
        int maxScroll = Math.max(0, filtered.size() - VISIBLE_ROWS);
        listScroll = Math.clamp(listScroll, 0, maxScroll);

        for (int row = 0; row < VISIBLE_ROWS && listScroll + row < filtered.size(); row++) {
            int position = filtered.get(listScroll + row);
            DraftEntry entry = entries.get(position);
            EntryDisplay display = display(entry);
            int y = LIST_Y + row * ROW_H;
            boolean hover = inside(mouseX, mouseY, LIST_X, y, LIST_W, ROW_CONTENT_H);
            drawRow(graphics, LIST_X, y, LIST_W, ROW_CONTENT_H, position == selectedPosition, hover);
            itemSlot(graphics, display.icon(), LIST_X + 3, y + 2);
            drawText(graphics, display.name(), LIST_X + 25, y + 2, LIST_W - 65, TEXT);
            drawText(graphics, display.description(), LIST_X + 25, y + 12, LIST_W - 30, MUTED);
            String chance = probability(entry);
            graphics.drawString(font, chance, LIST_X + LIST_W - 5 - font.width(chance), y + 2, MUTED, false);
        }
        if (filtered.isEmpty()) {
            drawText(graphics, Component.translatable("screen.trs.config.no_results").getString(), LIST_X + 8, LIST_Y + 10, LIST_W - 16, 0xFFFFFFFF);
        }
        listBar.render(graphics, listScroll, maxScroll);
        graphics.fill(FORM_X - 6, 33, FORM_X - 5, 205, 0xFF8B8B8B);
        drawLabel(graphics, "reward_target", FORM_X, 57, 195);
        drawLabel(graphics, "weight", FORM_X, 91, 62);
        drawLabel(graphics, "count_min", FORM_X + COLUMN_STEP, 91, 62);
        drawLabel(graphics, "count_max", FORM_X + COLUMN_STEP * 2, 91, 62);
        drawLabel(graphics, "price_min", FORM_X, 125, 62);
        drawLabel(graphics, "price_max", FORM_X + COLUMN_STEP, 125, 62);
        drawLabel(graphics, "reward_value", FORM_X + COLUMN_STEP * 2, 125, 62);
        DraftEntry selected = selectedEntry();
        if (selected != null) {
            EntryDisplay display = display(selected);
            itemSlot(graphics, display.icon(), FORM_X, 187);
            drawText(graphics, display.name(), FORM_X + 23, 187, 171, TEXT);
            int duplicates = duplicateCount(selected);
            if (duplicates > 1) {
                drawLabel(graphics, Component.translatable("screen.trs.config.duplicate", duplicates), FORM_X + 23, 197, 171, WARNING);
            } else if (!selected.componentsJson.isBlank() || !selected.customDataJson.isBlank()) {
                drawLabel(graphics, "advanced_preserved", FORM_X + 23, 197, 171);
            } else {
                drawText(graphics, display.description(), FORM_X + 23, 197, 171, MUTED);
            }
        }
        drawStatus(graphics);
    }

    private void renderPicker(GuiGraphics graphics, int mouseX, int mouseY) {
        panel(graphics, PICKER_X, PICKER_Y, PICKER_W, PICKER_H);
        drawLabel(graphics, "choose_item", PICKER_LIST_X, PICKER_Y + 6, PICKER_LIST_W);
        recess(graphics, PICKER_LIST_X - 1, PICKER_LIST_Y - 1, PICKER_LIST_W + 2, PICKER_ROWS * PICKER_ROW_H + 1);
        List<PickerEntry> results = pickerResults();
        for (int row = 0; row < PICKER_ROWS && pickerScroll + row < results.size(); row++) {
            PickerEntry entry = results.get(pickerScroll + row);
            int y = PICKER_LIST_Y + row * PICKER_ROW_H;
            boolean hover = inside(mouseX, mouseY, PICKER_LIST_X, y, PICKER_LIST_W, PICKER_ROW_H - 1);
            drawRow(graphics, PICKER_LIST_X, y, PICKER_LIST_W, PICKER_ROW_H - 1, false, hover);
            itemSlot(graphics, itemStack(entry.id), PICKER_LIST_X + 3, y + 1);
            drawText(graphics, entry.name, PICKER_LIST_X + 25, y + 1, PICKER_LIST_W - 67, TEXT);
            drawText(graphics, entry.id, PICKER_LIST_X + 25, y + 11, PICKER_LIST_W - 30, MUTED);
            if (pickerMode == PickerMode.INVENTORY) {
                String count = "×" + entry.count;
                graphics.drawString(font, count, PICKER_LIST_X + PICKER_LIST_W - 5 - font.width(count), y + 1, MUTED, false);
            }
        }
        pickerBar.render(graphics, pickerScroll, Math.max(0, results.size() - PICKER_ROWS));
        drawLabel(graphics, Component.translatable("screen.trs.config.result_count", results.size()),
                PICKER_LIST_X, PICKER_Y + PICKER_H - 18, 240, MUTED);
    }

    private void drawStatus(GuiGraphics graphics) {
        if (status == null || status.isBlank()) return;
        boolean ok = "OK".equals(status);
        Component text = ok ? Component.translatable("screen.trs.config.status.ok")
                : status.startsWith("screen.trs.config.") ? Component.translatable(status) : Component.literal(status);
        drawLabel(graphics, text, LIST_X, 236, DESIGN_W - 2 * LIST_X, ok ? 0xFF2D622D : WARNING);
    }

    private void drawLabel(GuiGraphics graphics, String key, int x, int y, int width) {
        drawLabel(graphics, Component.translatable("screen.trs.config." + key), x, y, width, MUTED);
    }

    private void drawLabel(GuiGraphics graphics, Component label, int x, int y, int width, int color) {
        drawText(graphics, label.getString(), x, y, width, color);
    }

    private void drawText(GuiGraphics graphics, String text, int x, int y, int width, int color) {
        String display = font.width(text) <= width ? text : font.plainSubstrByWidth(text, width - font.width("…")) + "…";
        graphics.drawString(font, display, x, y, color, false);
    }

    static void panel(GuiGraphics graphics, int x, int y, int w, int h) {
        graphics.fill(x + 1, y, x + w - 1, y + h, 0xFF161616);
        graphics.fill(x, y + 1, x + w, y + h - 1, 0xFF161616);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF555555);
        graphics.fill(x + 1, y + 1, x + w - 2, y + 3, 0xFFFFFFFF);
        graphics.fill(x + 1, y + 3, x + 3, y + h - 2, 0xFFFFFFFF);
        graphics.fill(x + 3, y + 3, x + w - 3, y + h - 3, 0xFFC6C6C6);
    }

    private static void recess(GuiGraphics graphics, int x, int y, int w, int h) {
        graphics.fill(x, y, x + w, y + h, 0xFFFFFFFF);
        graphics.fill(x, y, x + w - 1, y + h - 1, 0xFF373737);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF8B8B8B);
    }

    private static void itemSlot(GuiGraphics graphics, ItemStack icon, int x, int y) {
        recess(graphics, x, y, 18, 18);
        if (!icon.isEmpty()) graphics.renderItem(icon, x + 1, y + 1);
    }

    private static void drawRow(GuiGraphics graphics, int x, int y, int w, int h, boolean selected, boolean hovered) {
        graphics.fill(x, y, x + w, y + h, selected ? 0xFFEFEFEF : hovered ? 0xFFD6D6D6 : 0xFFBFBFBF);
        if (selected) graphics.renderOutline(x, y, w, h, 0xFF555555);
    }

    private Integer rowAt(double mouseX, double mouseY) {
        int x = lx(mouseX);
        int y = ly(mouseY);
        int listX = pickerOpen ? PICKER_LIST_X : LIST_X;
        int listY = pickerOpen ? PICKER_LIST_Y : LIST_Y;
        int listW = pickerOpen ? PICKER_LIST_W : LIST_W;
        int rowHeight = pickerOpen ? PICKER_ROW_H : ROW_H;
        int rowCount = pickerOpen ? PICKER_ROWS : VISIBLE_ROWS;
        if (!inside(x, y, listX, listY, listW, rowHeight * rowCount)) return null;
        int row = (y - listY) / rowHeight;
        if ((y - listY) % rowHeight >= (pickerOpen ? PICKER_ROW_H - 1 : ROW_CONTENT_H)) return null;
        if (pickerOpen) {
            int index = pickerScroll + row;
            return index < pickerResults().size() ? index : null;
        }
        List<Integer> filtered = filteredPositions();
        int index = listScroll + row;
        return index < filtered.size() ? filtered.get(index) : null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return super.mouseClicked(mouseX, mouseY, button);
        int x = lx(mouseX);
        int y = ly(mouseY);
        if (pickerOpen && pickerBar.contains(x, y)) {
            pickerScroll = pickerBar.press(y, pickerScroll, Math.max(0, pickerResults().size() - PICKER_ROWS));
            return true;
        }
        if (!pickerOpen && listBar.contains(x, y)) {
            listScroll = listBar.press(y, listScroll, Math.max(0, filteredPositions().size() - VISIBLE_ROWS));
            return true;
        }
        if (saveState.isPending()) return true;
        var target = ReleaseClick.buttonAt(children(), mouseX, mouseY);
        if (buttonClick.press(target)) {
            setFocused(target);
            return true;
        }
        if (rowClick.press(rowAt(mouseX, mouseY))) return true;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (button == 0 && pickerBar.dragging()) {
            pickerScroll = pickerBar.drag(ly(mouseY), Math.max(0, pickerResults().size() - PICKER_ROWS));
            return true;
        }
        if (button == 0 && listBar.dragging()) {
            listScroll = listBar.drag(ly(mouseY), Math.max(0, filteredPositions().size() - VISIBLE_ROWS));
            return true;
        }
        if (button == 0 && (buttonClick.isArmed() || rowClick.isArmed())) return true;
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && (pickerBar.dragging() || listBar.dragging())) {
            pickerBar.release();
            listBar.release();
            return true;
        }
        if (button == 0 && buttonClick.isArmed()) {
            var target = ReleaseClick.buttonAt(children(), mouseX, mouseY);
            if (buttonClick.release(target) && !saveState.isPending()) {
                target.playDownSound(minecraft.getSoundManager());
                target.onPress();
            }
            return true;
        }
        if (button == 0 && rowClick.isArmed()) {
            Integer target = rowAt(mouseX, mouseY);
            if (rowClick.release(target) && !saveState.isPending()) {
                if (pickerOpen) choosePickerEntry(pickerResults().get(target));
                else selectPosition(target);
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int x = lx(mouseX);
        int y = ly(mouseY);
        if (pickerBar.dragging() || listBar.dragging()) return true;
        rowClick.cancel();
        int delta = (int) -Math.signum(scrollY);
        if (pickerOpen && inside(x, y, PICKER_X, PICKER_Y, PICKER_W, PICKER_H)) {
            pickerScroll = Math.max(0, Math.min(Math.max(0, pickerResults().size() - PICKER_ROWS), pickerScroll + delta));
            return true;
        }
        if (!pickerOpen && inside(x, y, LIST_X, LIST_Y, LIST_W + 10, VISIBLE_ROWS * ROW_H)) {
            listScroll = Math.max(0, Math.min(Math.max(0, filteredPositions().size() - VISIBLE_ROWS), listScroll + delta));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        return saveState.isPending() || super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return saveState.isPending() || super.charTyped(character, modifiers);
    }

    @Override
    public void onClose() {
        if (saveState.isPending()) {
            status = "screen.trs.config.saving";
            return;
        }
        storeForm();
        if (saveState.isDirty()) {
            status = "screen.trs.config.unsaved_close";
            return;
        }
        super.onClose();
    }

    private void renderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = lx(mouseX);
        int y = ly(mouseY);
        if (pickerOpen) {
            List<PickerEntry> results = pickerResults();
            for (int row = 0; row < PICKER_ROWS && pickerScroll + row < results.size(); row++) {
                if (inside(x, y, PICKER_LIST_X, PICKER_LIST_Y + row * PICKER_ROW_H, PICKER_LIST_W, PICKER_ROW_H - 1)) {
                    PickerEntry entry = results.get(pickerScroll + row);
                    graphics.renderComponentTooltip(font, List.of(Component.literal(entry.name), Component.literal(entry.id)), mouseX, mouseY);
                    return;
                }
            }
            return;
        }
        if (inside(x, y, LIST_X, 235, DESIGN_W - 2 * LIST_X, 10) && status != null && !status.isBlank()) {
            Component text = "OK".equals(status) ? Component.translatable("screen.trs.config.status.ok")
                    : status.startsWith("screen.trs.config.") ? Component.translatable(status) : Component.literal(status);
            graphics.renderTooltip(font, text, mouseX, mouseY);
            return;
        }
        List<Integer> filtered = filteredPositions();
        for (int row = 0; row < VISIBLE_ROWS; row++) {
            int index = listScroll + row;
            if (index >= filtered.size()) break;
            if (inside(x, y, LIST_X, LIST_Y + row * ROW_H, LIST_W, ROW_CONTENT_H)) {
                DraftEntry entry = entries.get(filtered.get(index));
                graphics.renderComponentTooltip(font, List.of(Component.literal(display(entry).name()), Component.literal(display(entry).description())), mouseX, mouseY);
                return;
            }
        }
    }

    void reloadRewardTab() {
        PacketDistributor.sendToServer(oldAction(ConfigEditorActionPayload.ACTION_SELECT_LEVEL, level));
    }

    private ConfigEditorActionPayload oldAction(int action, int targetLevel) {
        return new ConfigEditorActionPayload(action, targetLevel, -1, "", "", 1, 1, 1, 1, 1, 0, -1, "", "");
    }

    private DraftEntry selectedEntry() {
        return selectedPosition >= 0 && selectedPosition < entries.size() ? entries.get(selectedPosition) : null;
    }

    private int findEntryPosition(int originalIndex) {
        for (int i = 0; i < entries.size(); i++) if (entries.get(i).originalIndex == originalIndex) return i;
        return -1;
    }

    private int duplicateCount(DraftEntry target) {
        int count = 0;
        for (DraftEntry entry : entries) {
            if (entry.rewardType.equals(target.rewardType) && entry.selectorType.equals(target.selectorType)
                    && normalizeRewardTarget(entry).equals(normalizeRewardTarget(target))) count++;
        }
        return count;
    }

    private int clampScroll(int scroll) {
        return Math.max(0, Math.min(Math.max(0, entries.size() - VISIBLE_ROWS), scroll));
    }

    private int sx(int x) { return originX + Math.round(x * layoutScale); }
    private int sy(int y) { return originY + Math.round(y * layoutScale); }
    private int sw(int w) { return Math.max(1, Math.round(w * layoutScale)); }
    private int sh(int h) { return Math.max(1, Math.round(h * layoutScale)); }
    private int lx(double x) { return Math.round((float) ((x - originX) / Math.max(layoutScale, 0.0001F))); }
    private int ly(double y) { return Math.round((float) ((y - originY) / Math.max(layoutScale, 0.0001F))); }

    private static boolean inside(int x, int y, int bx, int by, int bw, int bh) {
        return x >= bx && x < bx + bw && y >= by && y < by + bh;
    }

    private static Integer parseInt(String value) {
        try { return Integer.parseInt(value.trim()); } catch (RuntimeException ignored) { return null; }
    }

    private static int parseIntOr(String value, int fallback) {
        Integer parsed = parseInt(value);
        return parsed == null ? fallback : parsed;
    }

    private static String normalizeSelector(String type, String value) {
        String result = value == null ? "" : value.trim();
        return "tag".equals(type) && result.startsWith("#") ? result.substring(1) : result;
    }

    private static String normalizeRewardTarget(DraftEntry entry) {
        String type = RewardTypes.normalizeType(entry.rewardType);
        if (RewardTypes.EXPERIENCE.equals(type) || RewardTypes.TIDE.equals(type)) return "";
        if (RewardTypes.ITEM.equals(type)) return normalizeSelector(entry.selectorType, entry.selectorValue);
        return entry.selectorValue == null ? "" : entry.selectorValue.trim().toLowerCase(Locale.ROOT);
    }

    private static String defaultTarget(String rewardType) {
        return switch (RewardTypes.normalizeType(rewardType)) {
            case RewardTypes.ITEM -> "minecraft:diamond";
            case RewardTypes.EFFECT -> "minecraft:luck";
            case RewardTypes.CURRENCY -> "trs:vss|viscript_shop:money";
            case RewardTypes.MODIFIER -> RewardTypes.FREE_OBSERVE;
            default -> "";
        };
    }

    private static Component selectorModeText(DraftEntry entry) {
        if (RewardTypes.ITEM.equals(entry.rewardType)) {
            return Component.translatable("screen.trs.config.type." + entry.selectorType);
        }
        if (RewardTypes.MODIFIER.equals(entry.rewardType)) {
            return Component.translatable("reward.trs.modifier." + entry.selectorValue, Math.max(0, parseIntOr(entry.rewardValue, 0)));
        }
        return Component.translatable("screen.trs.config.target_type." + entry.rewardType);
    }

    private static ItemStack rewardIcon(DraftEntry entry) {
        if (RewardTypes.ITEM.equals(entry.rewardType)) {
            return "id".equals(entry.selectorType) ? itemStack(entry.selectorValue) : ItemStack.EMPTY;
        }
        int amount = Math.max(1, parseIntOr(entry.countMin, 1));
        int value = Math.max(0, parseIntOr(entry.rewardValue, 0));
        int amplifier = RewardTypes.EFFECT.equals(entry.rewardType) ? Math.max(0, value - 1) : 0;
        return RewardTypes.createDisplayStack(entry.rewardType, normalizeRewardTarget(entry), amount, amplifier, value);
    }

    private static String rewardDisplayName(DraftEntry entry) {
        if (RewardTypes.ITEM.equals(entry.rewardType) && "tag".equals(entry.selectorType)) {
            return "#" + normalizeRewardTarget(entry);
        }
        ItemStack stack = rewardIcon(entry);
        return stack.isEmpty() ? normalizeRewardTarget(entry) : stack.getHoverName().getString();
    }

    private static String rewardDescription(DraftEntry entry) {
        String target = normalizeRewardTarget(entry);
        if (!target.isBlank()) return target;
        return Component.translatable("screen.trs.config.reward_type." + entry.rewardType).getString();
    }

    private static String displayItemName(String id) {
        ItemStack stack = itemStack(id);
        return stack.isEmpty() ? id : stack.getHoverName().getString();
    }

    private static ItemStack itemStack(String value) {
        ResourceLocation id = ResourceLocation.tryParse(value == null ? "" : value.trim());
        if (id == null) return ItemStack.EMPTY;
        Item item = BuiltInRegistries.ITEM.get(id);
        return item == null || item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    private static String roman(int value) {
        return switch (value) { case 1 -> "I"; case 2 -> "II"; case 3 -> "III"; case 4 -> "IV"; case 5 -> "V"; default -> "?"; };
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private enum PickerMode { INVENTORY, REGISTRY }

    private record PickerEntry(String id, String name, int count, String componentsJson, String customDataJson) { }

    private record ParsedEntry(int weight, int countMin, int countMax, int priceMin, int priceMax, int rewardValue, String error) {
        private static ParsedEntry error(String error) { return new ParsedEntry(0, 0, 0, 0, 0, 0, error); }
    }

    private static final class DraftEntry {
        private final int originalIndex;
        private String rewardType;
        private String selectorType;
        private String selectorValue;
        private String rewardValue;
        private String weight;
        private String countMin;
        private String countMax;
        private String priceMin;
        private String priceMax;
        private String componentsJson;
        private String customDataJson;

        private DraftEntry(int originalIndex, String rewardType, String selectorType, String selectorValue, String rewardValue, String weight, String countMin,
                           String countMax, String priceMin, String priceMax, String componentsJson, String customDataJson) {
            this.originalIndex = originalIndex;
            this.rewardType = RewardTypes.normalizeType(rewardType);
            this.selectorType = selectorType;
            this.selectorValue = selectorValue;
            this.rewardValue = rewardValue;
            this.weight = weight;
            this.countMin = countMin;
            this.countMax = countMax;
            this.priceMin = priceMin;
            this.priceMax = priceMax;
            this.componentsJson = componentsJson == null ? "" : componentsJson;
            this.customDataJson = customDataJson == null ? "" : customDataJson;
        }

        private static DraftEntry from(OpenConfigScreenPayload.EntryPayload entry) {
            return new DraftEntry(entry.index(), entry.rewardType(), entry.selectorType(), entry.selectorValue(), Integer.toString(entry.rewardValue()), Integer.toString(entry.weight()),
                    Integer.toString(entry.countMin()), Integer.toString(entry.countMax()), Integer.toString(entry.priceMin()),
                    Integer.toString(entry.priceMax()), entry.componentsJson(), entry.customDataJson());
        }

        private DraftEntry copy() {
            return new DraftEntry(originalIndex, rewardType, selectorType, selectorValue, rewardValue, weight, countMin, countMax, priceMin, priceMax, componentsJson, customDataJson);
        }

        private String fingerprint() {
            return rewardType + '\u0000' + selectorType + '\u0000' + selectorValue + '\u0000' + rewardValue
                    + '\u0000' + weight + '\u0000' + countMin + '\u0000' + countMax + '\u0000' + priceMin + '\u0000' + priceMax;
        }
    }
}
