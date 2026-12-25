package com.trs.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public record TidalSpinPayload(int cardIndex, int spinMode, int tideValue, int points, int moonPhase, int[] symbols, boolean[] locked,
                               boolean[] rollingSlots, int[] orbs, int[] orbRanges, int[] orbCosts, int lockActions,
                               int handType, ResourceLocation rewardItem,
                               int rewardAmount)  {


    public static final PayloadCodec<TidalSpinPayload> STREAM_CODEC = new PayloadCodec<>() {
        @Override
        public void encode(FriendlyByteBuf buf, TidalSpinPayload value) {
            buf.writeVarInt(value.cardIndex());
            buf.writeVarInt(value.spinMode());
            buf.writeVarInt(value.tideValue());
            buf.writeVarInt(value.points());
            buf.writeVarInt(value.moonPhase());
            writeIntArray(buf, value.symbols(), 5);
            for (int i = 0; i < 5; i++) {
                buf.writeBoolean(i < value.locked().length && value.locked()[i]);
            }
            for (int i = 0; i < 5; i++) {
                buf.writeBoolean(i < value.rollingSlots().length && value.rollingSlots()[i]);
            }
            writeIntArray(buf, value.orbs(), 4);
            writeIntArray(buf, value.orbRanges(), 4);
            writeIntArray(buf, value.orbCosts(), 4);
            buf.writeVarInt(value.lockActions());
            buf.writeVarInt(value.handType());
            buf.writeUtf(value.rewardItem().toString());
            buf.writeVarInt(value.rewardAmount());
        }

        @Override
        public TidalSpinPayload decode(FriendlyByteBuf buf) {
            int cardIndex = buf.readVarInt();
            int spinMode = buf.readVarInt();
            int tideValue = buf.readVarInt();
            int points = buf.readVarInt();
            int moonPhase = buf.readVarInt();
            int[] symbols = readIntArray(buf, 5);
            boolean[] locked = new boolean[5];
            for (int i = 0; i < locked.length; i++) {
                locked[i] = buf.readBoolean();
            }
            boolean[] rollingSlots = new boolean[5];
            for (int i = 0; i < rollingSlots.length; i++) {
                rollingSlots[i] = buf.readBoolean();
            }
            int[] orbs = readIntArray(buf, 4);
            int[] orbRanges = readIntArray(buf, 4);
            int[] orbCosts = readIntArray(buf, 4);
            int lockActions = buf.readVarInt();
            int handType = buf.readVarInt();
            ResourceLocation rewardItem = new ResourceLocation(buf.readUtf());
            int rewardAmount = buf.readVarInt();
            return new TidalSpinPayload(cardIndex, spinMode, tideValue, points, moonPhase, symbols, locked, rollingSlots, orbs, orbRanges, orbCosts, lockActions, handType, rewardItem, rewardAmount);
        }
    };

    private static void writeIntArray(FriendlyByteBuf buf, int[] values, int expected) {
        for (int i = 0; i < expected; i++) {
            buf.writeVarInt(i < values.length ? values[i] : 0);
        }
    }

    private static int[] readIntArray(FriendlyByteBuf buf, int length) {
        int[] values = new int[length];
        for (int i = 0; i < length; i++) {
            values[i] = buf.readVarInt();
        }
        return values;
    }

}
