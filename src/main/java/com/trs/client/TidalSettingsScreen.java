package com.trs.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.trs.config.EditableConfigFile;
import com.trs.network.ConfigFilePayloads;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

final class TidalSettingsScreen extends Screen {
    private static final String PREFIX = "screen.trs.config.files.";
    private static final AtomicLong NEXT_REQUEST = new AtomicLong();
    private static final int PANEL_W = 416;
    private static final int PANEL_H = 248;
    private static final int FIRST_ROW_Y = 55;
    private static final int ROW_HEIGHT = 24;
    private static final int ROW_COUNT = 6;

    private final TidalConfigScreen rewards;
    private EditableConfigFile file = EditableConfigFile.GENERAL;
    private TidalSettingsForm form;
    private String revision = "";
    private String fileName = "";
    private Component status = Component.empty();
    private boolean confirmDiscard;
    private long pending;
    private long sentAt;
    private boolean savingRequest;
    private int group;
    private int scroll;
    private final EditorScrollbar scrollbar = new EditorScrollbar(391, FIRST_ROW_Y, ROW_COUNT * ROW_HEIGHT - 4, ROW_COUNT);
    private final ReleaseClick<net.minecraft.client.gui.components.AbstractButton> buttonClick = new ReleaseClick<>();
    private int entry;
    private int left;
    private int top;
    private float scale;
    private Button save;
    private final List<Label> labels = new ArrayList<>();
    private final Map<String, String> numericDrafts = new HashMap<>();
    private final Set<String> invalidFields = new HashSet<>();

    private record Label(Component text, int x, int y, int width) {}

    TidalSettingsScreen(TidalConfigScreen rewards) {
        super(Component.translatable(PREFIX + "title"));
        this.rewards = rewards;
    }

    @Override
    protected void init() {
        scale = Math.max(0.1F, Math.min(1.0F, Math.min((width - 16F) / PANEL_W, (height - 16F) / PANEL_H)));
        left = (width - sized(PANEL_W)) / 2;
        top = (height - sized(PANEL_H)) / 2;
        buttonClick.cancel();
        labels.clear();
        addButton(tr("rewards"), 8, 10, 78, this::onClose);
        for (EditableConfigFile section : EditableConfigFile.values()) {
            String key = section.name().toLowerCase(Locale.ROOT);
            Button tab = addButton(tr(key), 89 + section.ordinal() * 80, 10, 77, () -> choose(section));
            tab.active = section != file;
        }
        if (form != null) {
            if (file == EditableConfigFile.POOLS) buildCompensation();
            else buildFields();
        }
        addButton(tr("read"), 8, 211, 94, this::readAgain);
        save = addButton(tr("save"), 106, 211, 100, () -> request(true));
        addButton(tr("close"), 330, 211, 78, this::onClose);
        updateWidgets();
        if (pending == 0 && form == null && status.getString().isEmpty()) request(false);
    }

    private void buildFields() {
        List<TidalSettingsForm.Group> groups = form.groups(file);
        TidalSettingsForm.Group current = groups.get(group);
        addButton(tr("previous"), 11, 33, 23, () -> changeGroup(-1));
        addButton(tr("next"), 359, 33, 23, () -> changeGroup(1));
        Component heading = current.name().startsWith("@")
                ? Component.translatable(PREFIX + "alias", current.name().substring(1)) : tr("group." + current.name());
        labels.add(new Label(heading, 42, 38, 310));
        int last = Math.min(current.fields().size(), scroll + ROW_COUNT);
        for (int i = scroll; i < last; i++) {
            TidalSettingsForm.Field field = current.fields().get(i);
            int row = FIRST_ROW_Y + (i - scroll) * ROW_HEIGHT;
            Component name = tr("field." + field.name());
            labels.add(new Label(name, 13, row + 6, 162));
            if (field.name().equals("visible_levels")) {
                visibleLevels(field, row);
                continue;
            }
            switch (field.kind()) {
                case CHOICE -> fieldChoice(field, name, row);
                case VECTOR -> vector(field, name, row);
                case NUMBER, DECIMAL, TEXT -> edit(field.path(), name, form.text(field), field.kind(),
                        181, row, 201, value -> form.set(field.path(), value));
            }
        }

    }

    private void visibleLevels(TidalSettingsForm.Field field, int row) {
        JsonArray selected = form.vector(field);
        String[] roman = {"I", "II", "III", "IV", "V"};
        for (int i = 0; i < roman.length; i++) {
            JsonPrimitive level = new JsonPrimitive(i + 1);
            Button button = addButton(Component.literal(roman[i]), 181 + i * 41, row, 37, () -> {
                if (selected.contains(level)) {
                    if (selected.size() == 1) {
                        status = tr("keep_level");
                        return;
                    }
                    selected.remove(level);
                } else {
                    selected.add(level);
                }
                form.set(field.path(), selected);
                edited();
                rebuildWidgets();
            });
            boolean enabled = selected.contains(level);
            button.setTooltip(Tooltip.create(tr(enabled ? "value.true" : "value.false")));
            if (enabled) button.setMessage(button.getMessage().copy().withColor(0xFFF0AB));
        }
    }

    private void fieldChoice(TidalSettingsForm.Field field, Component name, int row) {
        List<String> options = field.options();
        String current = form.text(field);
        if (!options.contains(current)) current = field.fallback();
        boolean toggle = options.equals(List.of("true", "false"));
        choice(name, options, current, 181, row, 201, value ->
            form.set(field.path(), toggle ? new JsonPrimitive(Boolean.parseBoolean(value)) : new JsonPrimitive(value)));
    }

    private void choice(Component name, List<String> options, String current, int x, int y, int w, Consumer<String> update) {
        var widget = CycleButton.builder((String value) -> tr("value." + value)).withValues(options).withInitialValue(current)
                .displayOnlyValue().withTooltip(ignored -> Tooltip.create(name))
                .create(left + sized(x), top + sized(y), sized(w), sized(19), name, (button, value) -> {
                    if (pending != 0) return;
                    update.accept(value);
                    edited();
                });
        addRenderableWidget(widget);
    }

    private void vector(TidalSettingsForm.Field field, Component name, int row) {
        JsonArray numbers = form.vector(field);
        int count = Math.min(numbers.size(), 7);
        int box = 195 / Math.max(1, count);
        for (int i = 0; i < count; i++) {
            int index = i;
            Component label = field.name().equals("reward_levels")
                    ? tr("hand." + i) : Component.translatable(PREFIX + "value_index", name, i + 1);
            if (i == 0 && field.name().equals("reward_levels")) {
                labels.add(new Label(Component.literal("0"), 191, row + 6, 20));
                continue;
            }
            edit(field.path() + "[" + i + "]", label, numbers.get(i).getAsString(), TidalSettingsForm.Kind.VECTOR,
                    181 + i * box, row, box - 3, value -> {
                        numbers.set(index, value);
                        form.set(field.path(), numbers);
                    });
        }
    }

    private void buildCompensation() {
        JsonArray items = compensation();
        addButton(tr("previous"), 11, 33, 23, () -> changeGroup(-1));
        addButton(tr("next"), 359, 33, 23, () -> changeGroup(1));
        labels.add(new Label(tr("group.level_" + (group + 1)), 42, 38, 300));
        addButton(tr("add"), 251, 56, 68, () -> {
            if (!invalidFields.isEmpty()) return;
            JsonObject item = new JsonObject();
            item.addProperty("id", "minecraft:iron_nugget");
            JsonObject row = new JsonObject();
            row.add("item", item);
            row.addProperty("weight", 1);
            row.addProperty("count_min", 1);
            row.addProperty("count_max", 1);
            items.add(row);
            form.set(compensationKey(), items);
            changeEntry(items.size() - 1);
        });
        if (items.isEmpty()) {
            labels.add(new Label(tr("no_entries"), 13, 63, 218));
            return;
        }
        var row = items.get(entry).getAsJsonObject();
        var item = row.getAsJsonObject("item");
        boolean isTag = item.has("tag");
        String id = item.get(isTag ? "tag" : "id").getAsString();
        addButton(tr("previous"), 11, 56, 23, () -> changeEntry(Math.floorMod(entry - 1, items.size())));
        addButton(tr("next"), 205, 56, 23, () -> changeEntry((entry + 1) % items.size()));
        labels.add(new Label(Component.translatable(PREFIX + "entry", entry + 1, items.size()), 42, 62, 160));
        addButton(tr("delete"), 322, 56, 74, () -> {
            if (!invalidFields.isEmpty()) return;
            items.remove(entry);
            changeEntry(Math.max(0, Math.min(entry, items.size() - 1)));
        });
        labels.add(new Label(tr("field.selector"), 13, 93, 160));
        choice(tr("field.selector"), List.of("id", "tag"), isTag ? "tag" : "id", 181, 87, 201, value -> {
            String previous = isTag ? "tag" : "id";
            item.add(value, item.remove(previous));
            rebuildWidgets();
        });
        labels.add(new Label(tr("field.target"), 13, 117, 160));
        edit(compensationKey() + ".target", tr("field.target"), id, TidalSettingsForm.Kind.TEXT, 181, 111, 201,
                value -> item.add(isTag ? "tag" : "id", value));
        for (int i = 0; i < 3; i++) {
            String key = List.of("weight", "count_min", "count_max").get(i);
            int y = 135 + i * ROW_HEIGHT;
            Component name = tr("field." + (i == 0 ? key : "item_" + key));
            labels.add(new Label(name, 13, y + 6, 160));
            edit(compensationKey() + "." + key, name, row.get(key).getAsString(), TidalSettingsForm.Kind.NUMBER,
                    181, y, 201, value -> row.add(key, value));
        }
    }

    private String compensationKey() { return "abandon" + (group + 1); }

    private JsonArray compensation() {
        var value = form.value(compensationKey());
        return value != null && value.isJsonArray() ? value.getAsJsonArray() : new JsonArray();
    }

    private void changeEntry(int next) {
        if (!invalidFields.isEmpty()) return;
        numericDrafts.keySet().removeIf(key -> key.startsWith(compensationKey() + "."));
        invalidFields.removeIf(key -> key.startsWith(compensationKey() + "."));
        entry = next;
        edited();
        rebuildWidgets();
    }

    private void edit(String key, Component label, String value, TidalSettingsForm.Kind kind,
                      int x, int y, int w, Consumer<JsonPrimitive> update) {
        EditBox box = new EditBox(font, left + sized(x), top + sized(y), sized(w), sized(19), label);
        box.setMaxLength(kind == TidalSettingsForm.Kind.TEXT ? 512 : 20);
        box.setValue(numericDrafts.getOrDefault(key, value));
        box.setTooltip(Tooltip.create(label));
        box.setResponder(text -> {
            if (pending != 0) return;
            try {
                update.accept(TidalSettingsForm.parseValue(kind, text));
                numericDrafts.remove(key);
                invalidFields.remove(key);
            } catch (NumberFormatException invalid) {
                numericDrafts.put(key, text);
                invalidFields.add(key);
            }
            box.setTextColor(invalidFields.contains(key) ? 0xFFFF8888 : 0xFFE0E0E0);
            edited();
        });
        box.setTextColor(invalidFields.contains(key) ? 0xFFFF8888 : 0xFFE0E0E0);
        addRenderableWidget(box);
    }

    private Button addButton(Component label, int x, int y, int w, Runnable action) {
        return addRenderableWidget(Button.builder(label, button -> action.run())
                .bounds(left + sized(x), top + sized(y), sized(w), sized(19)).build());
    }

    private int sized(int value) { return Math.max(1, Math.round(value * scale)); }
    private static Component tr(String key) { return Component.translatable(PREFIX + key); }
    private boolean changed() { return form != null && (form.changed() || !invalidFields.isEmpty()); }

    private void edited() {
        confirmDiscard = false;
        status = invalidFields.isEmpty() ? Component.empty() : tr("invalid_number");
        updateWidgets();
    }

    private void updateWidgets() {
        if (pending != 0 && getFocused() instanceof EditBox) setFocused(null);
        if (save != null) save.active = pending == 0 && !revision.isEmpty() && changed() && invalidFields.isEmpty();
    }

    private boolean canLeave() {
        if (pending != 0) return false;
        if (!changed()) return true;
        status = tr("unsaved");
        return false;
    }

    private void changeGroup(int direction) {
        if (pending != 0 || (file == EditableConfigFile.POOLS && !invalidFields.isEmpty())) return;
        int count = file == EditableConfigFile.POOLS ? 5 : form.groups(file).size();
        group = Math.floorMod(group + direction, count);
        scrollbar.release();
        scroll = 0;
        entry = 0;
        rebuildWidgets();
    }

    private void moveScroll(int delta) {
        setScroll(Math.clamp(scroll + delta, 0, maxScroll()));
    }

    private int maxScroll() {
        return form == null || file == EditableConfigFile.POOLS ? 0
                : Math.max(0, form.groups(file).get(group).fields().size() - ROW_COUNT);
    }

    private void setScroll(int next) {
        if (next == scroll) return;
        scroll = next;
        rebuildWidgets();
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (scrollbar.dragging() || buttonClick.isArmed()) return true;
        if (x >= left && x < left + sized(PANEL_W) && y >= top + sized(FIRST_ROW_Y) && y < top + sized(202) && dy != 0) {
            moveScroll(dy > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(x, y, dx, dy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        return pending != 0 || super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return pending != 0 || super.charTyped(character, modifiers);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button != 0) return super.mouseClicked(x, y, button);
        double localY = (y - top) / scale;
        if (maxScroll() > 0 && scrollbar.contains((x - left) / scale, localY)) {
            setScroll(scrollbar.press(localY, scroll, maxScroll()));
            return true;
        }
        var target = ReleaseClick.buttonAt(children(), x, y);
        if (buttonClick.press(target)) {
            setFocused(target);
            return true;
        }
        if (pending != 0) return true;
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button == 0 && scrollbar.dragging()) {
            setScroll(scrollbar.drag((y - top) / scale, maxScroll()));
            return true;
        }
        if (button == 0 && buttonClick.isArmed()) return true;
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button == 0 && scrollbar.dragging()) {
            scrollbar.release();
            return true;
        }
        if (button == 0 && buttonClick.isArmed()) {
            var target = ReleaseClick.buttonAt(children(), x, y);
            if (buttonClick.release(target) && pending == 0) {
                target.playDownSound(minecraft.getSoundManager());
                target.onPress();
            }
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    private void choose(EditableConfigFile section) {
        if (!canLeave()) return;
        file = section;
        group = 0;
        entry = 0;
        scroll = 0;
        revision = "";
        form = null;
        fileName = "";
        request(false);
        rebuildWidgets();
    }

    private void readAgain() {
        if (pending != 0) return;
        if (changed() && !confirmDiscard) {
            confirmDiscard = true;
            status = tr("confirm_discard");
            return;
        }
        confirmDiscard = false;
        request(false);
    }

    private void request(boolean saving) {
        if (pending != 0 || (saving && (revision.isEmpty() || !changed() || !invalidFields.isEmpty()))) return;
        pending = NEXT_REQUEST.incrementAndGet();
        savingRequest = saving;
        sentAt = Util.getMillis();
        status = tr(saving ? "saving" : "loading");
        updateWidgets();
        PacketDistributor.sendToServer(new ConfigFilePayloads.Request(file.ordinal(), pending,
                saving ? revision : "", saving ? form.serialize() : ""));
    }

    void receive(ConfigFilePayloads.Result result) {
        if (result.requestId() != pending || result.file() != file.ordinal()) return;
        pending = 0;
        if (!result.error().isEmpty()) {
            status = result.error().startsWith("screen.trs.config.")
                    ? Component.translatable(result.error()) : Component.literal(result.error());
        } else {
            try {
                form = new TidalSettingsForm(result.text());
                revision = result.revision();
                fileName = result.fileName();
                numericDrafts.clear();
                invalidFields.clear();
                if (file == EditableConfigFile.POOLS) entry = Math.max(0, Math.min(entry, compensation().size() - 1));
                status = savingRequest ? tr("saved") : Component.empty();
                rebuildWidgets();
            } catch (RuntimeException invalid) {
                form = null;
                revision = "";
                status = tr("failed");
                rebuildWidgets();
            }
        }
        updateWidgets();
    }

    @Override
    public void tick() {
        if (pending != 0 && Util.getMillis() - sentAt > 10_000L) {
            pending = 0;
            status = tr("timeout");
            updateWidgets();
        }
    }

    @Override
    public void onClose() {
        if (!canLeave()) return;
        minecraft.setScreen(rewards);
        rewards.reloadRewardTab();
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {}

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0x88000000);
        graphics.pose().pushPose();
        graphics.pose().translate(left, top, 0);
        graphics.pose().scale(scale, scale, 1);
        TidalConfigScreen.panel(graphics, 0, 0, PANEL_W, PANEL_H);
        int maximum = maxScroll();
        if (maximum > 0) scrollbar.render(graphics, scroll, maximum);
        for (Label label : labels) {
            graphics.drawString(font, font.plainSubstrByWidth(label.text().getString(), label.width()),
                    label.x(), label.y(), 0xFF383838, false);
        }
        graphics.drawString(font, font.plainSubstrByWidth(status.getString(), 390), 12, 235, 0xFF383838, false);
        if (status.getString().isEmpty() && !fileName.isEmpty()) {
            graphics.drawString(font, fileName, 12, 235, 0xFF505050, false);
        }
        graphics.pose().popPose();
        super.render(graphics, mouseX, mouseY, partialTick);
        var button = ReleaseClick.buttonAt(children(), mouseX, mouseY);
        if (buttonClick.isPressed(button)) ReleaseClick.drawPressed(graphics, button);
        if (mouseX >= left && mouseX < left + sized(PANEL_W)
                && mouseY >= top + sized(232) && mouseY < top + sized(PANEL_H)
                && font.width(status) > 390) graphics.renderTooltip(font, status, mouseX, mouseY);
    }
}
