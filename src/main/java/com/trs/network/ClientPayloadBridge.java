package com.trs.network;

import com.trs.network.OpenScreenPayload.CardPayload;

import java.util.List;

/**
 * Client-only bridge used by {@link NetworkHandler} to avoid loading client
 * classes on a dedicated server.
 */
public interface ClientPayloadBridge {
    ClientPayloadBridge NOOP = new ClientPayloadBridge() {
        @Override
        public void openScreen(List<CardPayload> cards) {
        }

        @Override
        public void updateCard(int index, CardPayload card) {
        }

        @Override
        public void closeScreen() {
        }
    };

    void openScreen(List<CardPayload> cards);

    void updateCard(int index, CardPayload card);

    void closeScreen();
}
