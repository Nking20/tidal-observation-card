package com.trs.client;

import com.trs.network.ClientPayloadBridge;
import com.trs.network.OpenScreenPayload.CardPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

import java.util.List;

/**
 * Physical-client implementation for handling UI payload side effects.
 */
public final class ClientPayloadBridgeImpl implements ClientPayloadBridge {
    @Override
    public void openScreen(List<CardPayload> cards) {
        TidalClientData.setCards(cards);
        Minecraft.getInstance().setScreen(new TidalScreen());
        playClientSound("minecraft:block.bubble_column.upwards_inside", 0.8F, 1.0F);
    }

    @Override
    public void updateCard(int index, CardPayload card) {
        CardPayload previous = TidalClientData.getCard(index);
        TidalClientData.updateCard(index, card);
        playClientFeedback(previous, card);
    }

    @Override
    public void closeScreen() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TidalScreen) {
            mc.setScreen(null);
        }
        TidalClientData.clear();
    }

    private static void playClientFeedback(CardPayload previous, CardPayload current) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || current == null) {
            return;
        }
        int previousState = previous == null ? -1 : previous.state();
        int currentState = current.state();
        if (previousState == 0 && currentState == 1) {
            playClientSound("minecraft:item.book.page_turn", 0.85F, 1.0F);
        } else if (previousState == 1 && currentState == 2) {
            playClientSound("minecraft:entity.player.levelup", 0.62F, 0.92F);
        } else if (previousState == 1 && currentState == 3) {
            playClientSound("minecraft:particle.soul_escape", 0.85F, 1.0F);
        }
    }

    private static void playClientSound(String soundId, float volume, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        SoundEvent sound = BuiltInRegistries.SOUND_EVENT.get(ResourceLocation.parse(soundId));
        if (sound != null) {
            mc.player.playSound(sound, volume, pitch);
        }
    }
}
