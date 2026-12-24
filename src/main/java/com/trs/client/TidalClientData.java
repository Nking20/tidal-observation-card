package com.trs.client;

import com.trs.network.OpenScreenPayload;
import com.trs.network.TidalSpinPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.IdentityHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;

/**
 * Client‑side storage for the tidal observation card UI. When the server
 * sends an {@link OpenScreenPayload}, the client stores the serialized
 * representation of the current cards in this class. Subsequent
 * {@link com.trs.network.UpdateCardPayload} messages update individual
 * entries. The {@link TidalScreen} queries this state to render the
 * UI without holding its own copy of the data.
 */
public final class TidalClientData {

    /** Immutable snapshot of all configured card pages. */
    private static List<OpenScreenPayload.CardPayload> cards = List.of();
    private static final Map<CompoundTag, ItemStack> DISPLAY_ITEMS = new IdentityHashMap<>();
    private static String configRevision = "";
    private static Runnable jeiRefresh = () -> {};
    private static long viewToken;
    private static long requestId;
    private static int openedCount;
    private static TidalSpinPayload spinPayload;
    private static int tideValue;
    private static int preserveRemaining;
    private static int freeObserveUses;
    private static int observeDiscountUses;
    private static int observeDiscountPercent;

    public static void setJeiRefresh(Runnable refresh) {
        jeiRefresh = refresh == null ? () -> {} : refresh;
    }

    public static void refreshJei() {
        jeiRefresh.run();
    }

    /**
     * Replaces the current list of cards with a new snapshot from the server.
     * The provided list is copied to avoid accidental mutation.
     *
     * @param newCards the card payloads for all pages
     */
    public static void setCards(List<OpenScreenPayload.CardPayload> newCards) {
        cards = List.copyOf(newCards);
        DISPLAY_ITEMS.clear();
        openedCount = (int) cards.stream().filter(card -> card.state() > 0).count();
    }

    public static void setTideValue(int value) {
        tideValue = Math.max(0, value);
    }

    public static int getTideValue() {
        return tideValue;
    }

    public static void setPreserveRemaining(int value) {
        preserveRemaining = Math.max(0, value);
    }

    public static int getPreserveRemaining() {
        return preserveRemaining;
    }

    public static void setObserveBonuses(int freeUses, int discountUses, int discountPercent) {
        freeObserveUses = Math.max(0, freeUses);
        observeDiscountUses = Math.max(0, discountUses);
        observeDiscountPercent = Math.max(0, Math.min(100, discountPercent));
    }

    public static int getFreeObserveUses() {
        return freeObserveUses;
    }

    public static int getObserveDiscountUses() {
        return observeDiscountUses;
    }

    public static int getObserveDiscountPercent() {
        return observeDiscountPercent;
    }

    /**
     * Updates a single card entry by index. If the index is out of range,
     * this method silently ignores the update.
     *
     * @param index the index in the current card snapshot
     * @param card  the new card payload for the index
     */
    public static void updateCard(int index, OpenScreenPayload.CardPayload card) {
        if (index < 0 || index >= cards.size()) {
            return;
        }
        OpenScreenPayload.CardPayload previous = cards.get(index);
        DISPLAY_ITEMS.remove(previous.itemTag());
        openedCount += (card.state() > 0 ? 1 : 0) - (previous.state() > 0 ? 1 : 0);
        List<OpenScreenPayload.CardPayload> updated = new ArrayList<>(cards);
        updated.set(index, card);
        cards = List.copyOf(updated);
    }


    /** Clears all cached client card data. */
    public static long getViewToken() { return viewToken; }

    public static void setViewToken(long token) {
        viewToken = token;
        requestId = 0;
    }

    public static long nextRequestId() { return ++requestId; }

    public static void clear() {
        setViewToken(0);
        cards = List.of();
        DISPLAY_ITEMS.clear();
        openedCount = 0;
        spinPayload = null;
        tideValue = 0;
        preserveRemaining = 0;
        freeObserveUses = 0;
        observeDiscountUses = 0;
        observeDiscountPercent = 0;
    }

    public static void setSpin(TidalSpinPayload payload) {
        spinPayload = payload;
    }

    public static void clearSpin() {
        spinPayload = null;
    }

    public static TidalSpinPayload getSpin() {
        return spinPayload;
    }

    /**
     * Returns the card payload at the specified index, or {@code null} if the
     * index is invalid. The returned object is the live entry held by this
     * class and should not be mutated by callers.
     *
     * @param index the index in the current card snapshot
     * @return the card payload or {@code null}
     */
    public static OpenScreenPayload.CardPayload getCard(int index) {
        if (index < 0 || index >= cards.size()) {
            return null;
        }
        return cards.get(index);
    }

    /**
     * Returns the immutable current snapshot without allocating per frame. Useful for
     * rendering the full set of cards without risk of mutation.
     *
     * @return the immutable current card snapshot
     */
    public static List<OpenScreenPayload.CardPayload> getCards() {
        return cards;
    }

    public static int getCardCount() { return cards.size(); }
    public static int getOpenedCount() { return openedCount; }
    public static String getConfigRevision() { return configRevision; }
    public static void setConfigRevision(String revision) { configRevision = revision; }

    public static void clearConnection() {
        clear();
        configRevision = "";
    }

    public static ItemStack displayItem(CompoundTag tag) {
        return DISPLAY_ITEMS.computeIfAbsent(tag, item -> {
            Minecraft mc = Minecraft.getInstance();
            var registries = mc.getConnection() != null ? mc.getConnection().registryAccess() : RegistryAccess.EMPTY;
            return ItemStack.parseOptional(registries, item);
        }).copy();
    }

    // Prevent instantiation
    private TidalClientData() {}
}
