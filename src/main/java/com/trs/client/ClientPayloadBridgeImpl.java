package com.trs.client;

import com.trs.network.ClientPayloadBridge;
import com.trs.network.OpenConfigScreenPayload;
import com.trs.network.OpenHistoryPayload;
import com.trs.network.OpenScreenPayload.CardPayload;
import com.trs.network.TidalActionResultPayload;
import com.trs.network.TidalSpinPayload;
import com.trs.network.TrsConfigSyncPayload;
import com.trs.network.ConfigPoolSaveResultPayload;
import com.trs.network.ConfigFilePayloads;
import com.trs.config.TidalLevelsConfig;
import com.trs.config.TidalPoolsConfig;
import com.trs.config.TrsSetConfig;
import com.trs.config.TidalSpinConfig;
import net.minecraft.client.Minecraft;

import java.util.List;

/**
 * Physical-client implementation for handling UI payload side effects.
 */
public final class ClientPayloadBridgeImpl implements ClientPayloadBridge {
    @Override
    public void applyConfig(TrsConfigSyncPayload payload) {
        if (payload.revision().equals(TidalClientData.getConfigRevision())) return;
        TidalLevelsConfig.applySyncedRawText(payload.tidalLevelsJson());
        TidalPoolsConfig.applySyncedRawText(payload.tidalPoolsJson());
        TrsSetConfig.applySyncedRawText(payload.trsSetJson());
        TidalSpinConfig.applySyncedRawText(payload.tidalSpinJson());
        TidalClientData.setConfigRevision(payload.revision());
        TidalClientData.refreshJei();
    }

    @Override
    public void configSaveResult(ConfigPoolSaveResultPayload payload) {
        if (Minecraft.getInstance().screen instanceof TidalConfigScreen editor) editor.receiveSaveResult(payload);
    }

    @Override
    public void configFileResult(ConfigFilePayloads.Result payload) {
        if (Minecraft.getInstance().screen instanceof TidalSettingsScreen editor) editor.receive(payload);
    }
    @Override
    public void openScreen(List<CardPayload> cards, int tideValue, int preserveRemaining,
                           int freeObserveUses, int observeDiscountUses, int observeDiscountPercent, long viewToken) {
        TidalClientData.clearSpin();
        TidalClientData.setCards(cards);
        TidalClientData.setViewToken(viewToken);
        TidalClientData.setTideValue(tideValue);
        TidalClientData.setPreserveRemaining(preserveRemaining);
        TidalClientData.setObserveBonuses(freeObserveUses, observeDiscountUses, observeDiscountPercent);
        Minecraft.getInstance().setScreen(new TidalScreen());
        TidalUiSounds.play("minecraft:item.book.page_turn", 0.48F, 0.95F);
    }

    @Override
    public void updateCard(int index, CardPayload card, int tideValue, int preserveRemaining,
                           int freeObserveUses, int observeDiscountUses, int observeDiscountPercent) {
        CardPayload previous = TidalClientData.getCard(index);
        TidalClientData.setTideValue(tideValue);
        TidalClientData.setPreserveRemaining(preserveRemaining);
        TidalClientData.setObserveBonuses(freeObserveUses, observeDiscountUses, observeDiscountPercent);
        Minecraft mc = Minecraft.getInstance();
        if (previous != null && previous.state() == 0 && card != null && card.state() == 1
                && mc.screen instanceof TidalScreen tidalScreen) {
            tidalScreen.startObservationDraw(index, card);
            return;
        }
        TidalClientData.updateCard(index, card);
        playClientFeedback(previous, card);
    }

    @Override
    public void updateSpin(TidalSpinPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        TidalClientData.setTideValue(payload.tideValue());
        if (mc.screen instanceof TidalScreen tidalScreen) {
            tidalScreen.receiveSpinPayload(payload);
        } else {
            TidalClientData.setSpin(payload);
            mc.setScreen(new TidalScreen());
        }
    }

    @Override
    public void openConfigEditor(OpenConfigScreenPayload payload) {
        Minecraft.getInstance().setScreen(new TidalConfigScreen(payload));
    }

    @Override
    public void openHistory(OpenHistoryPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        net.minecraft.client.gui.screens.Screen returnScreen = null;
        if (mc.screen instanceof TidalScreen tidalScreen) {
            tidalScreen.preserveStateForSubscreenReturn();
            returnScreen = tidalScreen;
        }
        mc.setScreen(new TidalHistoryScreen(payload, returnScreen));
    }

    @Override
    public void showActionResult(TidalActionResultPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TidalScreen tidalScreen) {
            tidalScreen.receiveActionResult(payload);
        } else if (mc.screen instanceof TidalHistoryScreen history && history.returnScreen() instanceof TidalScreen tidalScreen) {
            tidalScreen.receiveActionResult(payload);
        }
    }

    @Override
    public void closeScreen() {
        TidalClientData.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TidalScreen
                || (mc.screen instanceof TidalHistoryScreen history && history.returnScreen() instanceof TidalScreen)) {
            mc.setScreen(null);
        }
    }

    private static void playClientFeedback(CardPayload previous, CardPayload current) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || current == null) {
            return;
        }
        int previousState = previous == null ? -1 : previous.state();
        int currentState = current.state();
        if (previousState == 0 && currentState == 1) {
            TidalUiSounds.reveal(current.revealedLevel());
        } else if (previousState == 1 && currentState == 2) {
            TidalUiSounds.redeem(current.revealedLevel());
        } else if (previousState == 1 && currentState == 3) {
            TidalUiSounds.play("minecraft:block.chiseled_bookshelf.insert", 0.38F, 0.92F);
        }
    }
}
