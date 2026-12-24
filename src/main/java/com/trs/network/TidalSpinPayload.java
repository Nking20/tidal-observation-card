package com.trs.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TidalSpinPayload(int cardIndex, int spinMode, int tideValue, int points, int moonPhase, int[] symbols, boolean[] locked,
                               boolean[] rollingSlots, int[] orbs, int[] orbRanges, int[] orbCosts, int lockActions,
                               int handType, ResourceLocation rewardItem,
                               int rewardAmount) implements CustomPacketPayload {
    public static final Type<TidalSpinPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "tidal_spin"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TidalSpinPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public void encode(RegistryFriendlyByteBuf buf, TidalSpinPayload value) {
            VarInt.write(buf, value.cardIndex());
            VarInt.write(buf, value.spinMode());
            VarInt.write(buf, value.tideValue());
            VarInt.write(buf, value.points());
            VarInt.write(buf, value.moonPhase());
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
            VarInt.write(buf, value.lockActions());
            VarInt.write(buf, value.handType());
            buf.writeUtf(value.rewardItem().toString());
            VarInt.write(buf, value.rewardAmount());
        }

        @Override
        public TidalSpinPayload decode(RegistryFriendlyByteBuf buf) {
            int cardIndex = VarInt.read(buf);
            int spinMode = VarInt.read(buf);
            int tideValue = VarInt.read(buf);
            int points = VarInt.read(buf);
            int moonPhase = VarInt.read(buf);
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
            int lockActions = VarInt.read(buf);
            int handType = VarInt.read(buf);
            ResourceLocation rewardItem = ResourceLocation.parse(buf.readUtf());
            int rewardAmount = VarInt.read(buf);
            return new TidalSpinPayload(cardIndex, spinMode, tideValue, points, moonPhase, symbols, locked, rollingSlots, orbs, orbRanges, orbCosts, lockActions, handType, rewardItem, rewardAmount);
        }
    };

    private static void writeIntArray(RegistryFriendlyByteBuf buf, int[] values, int expected) {
        for (int i = 0; i < expected; i++) {
            VarInt.write(buf, i < values.length ? values[i] : 0);
        }
    }

    private static int[] readIntArray(RegistryFriendlyByteBuf buf, int length) {
        int[] values = new int[length];
        for (int i = 0; i < length; i++) {
            values[i] = VarInt.read(buf);
        }
        return values;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
