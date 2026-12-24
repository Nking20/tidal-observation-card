package com.trs.network;

import com.trs.network.OpenScreenPayload.CardPayload;

import java.util.List;

/**
 * Client-only bridge used by {@link NetworkHandler} to avoid loading client
 * classes on a dedicated server.
 */
public interface ClientPayloadBridge {
    default void applyConfig(TrsConfigSyncPayload payload) {}
    default void configSaveResult(ConfigPoolSaveResultPayload payload) {}
    default void configFileResult(ConfigFilePayloads.Result payload) {}
    ClientPayloadBridge NOOP = new ClientPayloadBridge() {
        @Override
        public void openScreen(List<CardPayload> cards, int tideValue, int preserveRemaining,
                               int freeObserveUses, int observeDiscountUses, int observeDiscountPercent, long viewToken) {
        }

        @Override
        public void updateCard(int index, CardPayload card, int tideValue, int preserveRemaining,
                               int freeObserveUses, int observeDiscountUses, int observeDiscountPercent) {
        }

        @Override
        public void closeScreen() {
        }

        @Override
        public void openHistory(OpenHistoryPayload payload) {
        }

        @Override
        public void showActionResult(TidalActionResultPayload payload) {
        }
    };

    void openScreen(List<CardPayload> cards, int tideValue, int preserveRemaining,
                    int freeObserveUses, int observeDiscountUses, int observeDiscountPercent, long viewToken);

    void updateCard(int index, CardPayload card, int tideValue, int preserveRemaining,
                    int freeObserveUses, int observeDiscountUses, int observeDiscountPercent);

    default void updateSpin(TidalSpinPayload payload) {
    }

    default void openConfigEditor(OpenConfigScreenPayload payload) {
    }

    default void openHistory(OpenHistoryPayload payload) {
    }

    default void showActionResult(TidalActionResultPayload payload) {
    }

    void closeScreen();
}
