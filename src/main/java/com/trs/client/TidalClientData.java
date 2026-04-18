package com.trs.client;

import com.trs.network.OpenScreenPayload;
import java.util.ArrayList;
import java.util.List;

/**
 * Client‑side storage for the tidal observation card UI. When the server
 * sends an {@link OpenScreenPayload}, the client stores the serialized
 * representation of all twelve cards in this class. Subsequent
 * {@link com.trs.network.UpdateCardPayload} messages update individual
 * entries. The {@link TidalScreen} queries this state to render the
 * UI without holding its own copy of the data.
 */
public final class TidalClientData {

    /** Static list of card payloads. Always holds exactly 12 entries. */
    private static List<OpenScreenPayload.CardPayload> cards = new ArrayList<>(12);

    /**
     * Replaces the current list of cards with a new snapshot from the server.
     * The provided list is copied to avoid accidental mutation.
     *
     * @param newCards a list containing 12 card payloads
     */
    public static void setCards(List<OpenScreenPayload.CardPayload> newCards) {
        cards = new ArrayList<>(newCards);
    }

    /**
     * Updates a single card entry by index. If the index is out of range,
     * this method silently ignores the update.
     *
     * @param index the card index (0–11)
     * @param card  the new card payload for the index
     */
    public static void updateCard(int index, OpenScreenPayload.CardPayload card) {
        if (index < 0 || index >= cards.size()) {
            return;
        }
        cards.set(index, card);
    }


    /** Clears all cached client card data. */
    public static void clear() {
        cards = new ArrayList<>(12);
    }

    /**
     * Returns the card payload at the specified index, or {@code null} if the
     * index is invalid. The returned object is the live entry held by this
     * class and should not be mutated by callers.
     *
     * @param index the card index (0–11)
     * @return the card payload or {@code null}
     */
    public static OpenScreenPayload.CardPayload getCard(int index) {
        if (index < 0 || index >= cards.size()) {
            return null;
        }
        return cards.get(index);
    }

    /**
     * Returns an immutable copy of the current card list. Useful for
     * rendering the full set of cards without risk of mutation.
     *
     * @return a copy of the current card list
     */
    public static List<OpenScreenPayload.CardPayload> getCards() {
        return new ArrayList<>(cards);
    }

    // Prevent instantiation
    private TidalClientData() {}
}