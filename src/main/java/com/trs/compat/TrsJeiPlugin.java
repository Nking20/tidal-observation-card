package com.trs.compat;

import com.trs.TRSMod;
import com.trs.api.currency.TidalCurrencyApi;
import com.trs.client.TidalClientData;
import com.trs.config.TidalLevelsConfig;
import com.trs.config.TidalPoolsConfig;
import com.trs.config.TrsSetConfig;
import com.trs.currency.CurrencyRef;
import com.trs.registry.ModItems;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.advanced.ISimpleRecipeManagerPlugin;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IAdvancedRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@JeiPlugin
public final class TrsJeiPlugin implements IModPlugin, ISimpleRecipeManagerPlugin<TrsJeiPlugin.Entry> {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(TRSMod.MODID, "tidal_observation");
    private static final RecipeType<Entry> TYPE = new RecipeType<>(ID, Entry.class);
    private static final Snapshot EMPTY = new Snapshot(List.of(), Map.of(), Map.of());
    private static IJeiRuntime runtime;
    private Snapshot snapshot = EMPTY;
    private long previewRevision = -1L;
    private String configRevision = "";

    @Override
    public ResourceLocation getPluginUid() {
        return ID;
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        var icon = registration.getJeiHelpers().getGuiHelper().createDrawableItemLike(ModItems.TIDAL_OBSERVATION_CARD.get());
        registration.addRecipeCategories(new Category(icon));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalysts(TYPE, ModItems.TIDAL_OBSERVATION_CARD.get());
    }

    @Override
    public void registerAdvanced(IAdvancedRegistration registration) {
        registration.addTypedRecipeManagerPlugin(TYPE, this);
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
        TidalClientData.setJeiRefresh(TrsJeiPlugin::refreshCategory);
    }

    @Override
    public void onRuntimeUnavailable() {
        TidalClientData.setJeiRefresh(null);
        runtime = null;
        snapshot = EMPTY;
        configRevision = "";
        previewRevision = -1L;
    }

    /** Invalidate JEI's cached list of visible categories after the first config arrives or changes. */
    private static void refreshCategory() {
        if (runtime != null) runtime.getRecipeManager().unhideRecipeCategory(TYPE);
    }

    @Override
    public boolean isHandledInput(ITypedIngredient<?> input) {
        return !getRecipesForInput(input).isEmpty();
    }

    @Override
    public boolean isHandledOutput(ITypedIngredient<?> output) {
        return !getRecipesForOutput(output).isEmpty();
    }

    @Override
    public List<Entry> getRecipesForInput(ITypedIngredient<?> input) {
        return lookup(current().inputs(), input);
    }

    @Override
    public List<Entry> getRecipesForOutput(ITypedIngredient<?> output) {
        return lookup(current().outputs(), output);
    }

    @Override
    public List<Entry> getAllRecipes() {
        return current().entries();
    }

    private static List<Entry> lookup(Map<Item, List<Entry>> index, ITypedIngredient<?> focus) {
        return focus.getItemStack().map(stack -> index.getOrDefault(stack.getItem(), List.of())).orElse(List.of());
    }

    private Snapshot current() {
        Minecraft mc = Minecraft.getInstance();
        String revision = TidalClientData.getConfigRevision();
        if (mc.level == null || revision.isEmpty()) return EMPTY;
        long poolsRevision = TidalPoolsConfig.previewRevision();
        if (revision.equals(configRevision) && poolsRevision == previewRevision) return snapshot;
        var registries = mc.level.registryAccess();
        List<Entry> entries = new ArrayList<>();
        Map<Item, List<Entry>> inputs = new HashMap<>();
        Map<Item, List<Entry>> outputs = new HashMap<>();
        for (int level = 1; level <= 5; level++) {
            var config = TidalLevelsConfig.getLevel(level);
            var observe = TrsSetConfig.isBlindLevelObserveMode()
                    ? TidalLevelsConfig.getLevel(TrsSetConfig.getBlindLevelCostLevel()) : config;
            ItemStack observeItem = itemCurrency(observe.observeCurrency);
            ItemStack redeemItem = itemCurrency(config.redeemCurrency);
            List<TidalPoolsConfig.RewardPreview> rewards = TidalPoolsConfig.getRewardPreviews(level, registries);
            if (rewards.isEmpty()) continue;
            Entry entry = new Entry(level, observeItem, observe.observeCost,
                    currencyName(observe.observeCurrency), currencyName(config.redeemCurrency), rewards);
            entries.add(entry);
            if (!observeItem.isEmpty()) index(inputs, observeItem.getItem(), entry);
            if (!redeemItem.isEmpty() && !redeemItem.is(observeItem.getItem())) index(inputs, redeemItem.getItem(), entry);
            Set<Item> rewardItems = new HashSet<>();
            for (var reward : rewards) {
                for (ItemStack stack : reward.items()) rewardItems.add(stack.getItem());
            }
            for (Item item : rewardItems) index(outputs, item, entry);
        }
        inputs.replaceAll((item, recipes) -> List.copyOf(recipes));
        outputs.replaceAll((item, recipes) -> List.copyOf(recipes));
        snapshot = new Snapshot(List.copyOf(entries), Map.copyOf(inputs), Map.copyOf(outputs));
        configRevision = revision;
        previewRevision = poolsRevision;
        return snapshot;
    }

    private static void index(Map<Item, List<Entry>> index, Item item, Entry entry) {
        index.computeIfAbsent(item, ignored -> new ArrayList<>()).add(entry);
    }

    private static ItemStack itemCurrency(CurrencyRef currency) {
        return currency.isItem() ? TidalCurrencyApi.displayIcon(currency) : ItemStack.EMPTY;
    }

    private static Component currencyName(CurrencyRef currency) {
        String key = TidalCurrencyApi.displayTranslationKey(currency);
        return key.isBlank() ? Component.literal(currency.currencyId().toString()) : Component.translatable(key);
    }

    record Entry(int level, ItemStack observeItem, int observeCost, Component observeCurrency,
                 Component redeemCurrency, List<TidalPoolsConfig.RewardPreview> rewards) {}

    private record Snapshot(List<Entry> entries, Map<Item, List<Entry>> inputs, Map<Item, List<Entry>> outputs) {}

    private static final class Category implements IRecipeCategory<Entry> {
        private static final int COLUMNS = 7;
        private static final int ROWS = 5;
        private static final int GRID_X = 8;
        private static final int GRID_Y = 35;
        private static final IDrawable MATCH_BORDER = new IDrawable() {
            @Override
            public int getWidth() { return 18; }

            @Override
            public int getHeight() { return 18; }

            @Override
            public void draw(GuiGraphics graphics, int x, int y) {
                graphics.renderOutline(x, y, 18, 18, 0xFFFFB82E);
            }
        };

        private final IDrawable icon;

        private Category(IDrawable icon) {
            this.icon = icon;
        }

        @Override
        public RecipeType<Entry> getRecipeType() { return TYPE; }

        @Override
        public Component getTitle() { return Component.translatable("jei.trs.tidal_observation"); }

        @Override
        public IDrawable getIcon() { return icon; }

        @Override
        public int getWidth() { return 158; }

        @Override
        public int getHeight() { return 129; }

        @Override
        public void setRecipe(IRecipeLayoutBuilder layout, Entry entry, IFocusGroup focuses) {
            if (!entry.observeItem().isEmpty()) {
                layout.addInputSlot(GRID_X + 1, 8).setStandardSlotBackground().addItemStack(entry.observeItem());
            }
            Set<Item> focused = focuses.getItemStackFocuses(RecipeIngredientRole.OUTPUT)
                    .map(focus -> focus.getTypedValue().getIngredient().getItem())
                    .collect(Collectors.toSet());
            // Bring search matches into view even for long pools. Regular browsing keeps pool order.
            for (boolean showMatches : focused.isEmpty() ? List.of(false) : List.of(true, false)) {
                for (var reward : entry.rewards()) {
                    boolean matches = reward.items().stream().anyMatch(stack -> focused.contains(stack.getItem()));
                    if (matches != showMatches) continue;
                    boolean itemReward = !reward.items().isEmpty();
                    var slot = layout.addSlot(itemReward ? RecipeIngredientRole.OUTPUT : RecipeIngredientRole.RENDER_ONLY);
                    if (itemReward) {
                        slot.addItemStacks(reward.items());
                    } else {
                        slot.addItemStack(reward.icon());
                    }
                    if (matches) slot.setOverlay(MATCH_BORDER, -1, -1);
                    slot.addRichTooltipCallback((view, tooltip) -> {
                        var unit = Component.translatable("jei.trs.unit." + reward.type());
                        tooltip.add(Component.translatable("jei.trs.possible",
                                range(reward.countMin(), reward.countMax()), unit));
                        tooltip.add(Component.translatable("jei.trs.redeem",
                                range(reward.priceMin(), reward.priceMax()), entry.redeemCurrency()));
                    });
                }
            }
        }

        @Override
        public void createRecipeExtras(IRecipeExtrasBuilder extras, Entry entry, IFocusGroup focuses) {
            var slots = extras.getRecipeSlots().getSlots().stream()
                    .filter(slot -> slot.getRole() != RecipeIngredientRole.INPUT)
                    .toList();
            extras.addScrollGridWidget(slots, COLUMNS, ROWS).setPosition(GRID_X, GRID_Y);
        }

        @Override
        public void draw(Entry entry, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
            var font = Minecraft.getInstance().font;
            graphics.drawString(font, Component.translatable("jei.trs.level", entry.level()), 29, 2, 0x404040, false);
            var cost = Component.translatable("jei.trs.observe", entry.observeCost(), entry.observeCurrency());
            graphics.drawString(font, font.plainSubstrByWidth(cost.getString(), 127), 29, 13, 0x404040, false);
            graphics.drawString(font, Component.translatable("jei.trs.random_pool"), GRID_X, 25, 0x606060, false);
        }

        private static String range(int min, int max) {
            return min == max ? String.valueOf(min) : min + "–" + max;
        }
    }
}
