package com.trs.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/** Submits one reward-pool level as a single validated editor transaction. */
public record SaveConfigPoolPayload(int level, List<EntryPayload> entries, int selectedPosition, long requestId, String expectedRevision)
        implements CustomPacketPayload {
    public static final Type<SaveConfigPoolPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "save_config_pool"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SaveConfigPoolPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public void encode(RegistryFriendlyByteBuf buf, SaveConfigPoolPayload value) {
            VarInt.write(buf, value.level());
            VarInt.write(buf, value.entries().size());
            for (EntryPayload entry : value.entries()) {
                VarInt.write(buf, entry.originalIndex());
                buf.writeUtf(entry.rewardType());
                buf.writeUtf(entry.selectorType());
                buf.writeUtf(entry.selectorValue());
                VarInt.write(buf, entry.rewardValue());
                VarInt.write(buf, entry.weight());
                VarInt.write(buf, entry.countMin());
                VarInt.write(buf, entry.countMax());
                VarInt.write(buf, entry.priceMin());
                VarInt.write(buf, entry.priceMax());
                buf.writeUtf(entry.componentsJson());
                buf.writeUtf(entry.customDataJson());
            }
            VarInt.write(buf, value.selectedPosition());
            buf.writeLong(value.requestId());
            buf.writeUtf(value.expectedRevision(), 64);
        }

        @Override
        public SaveConfigPoolPayload decode(RegistryFriendlyByteBuf buf) {
            int level = VarInt.read(buf);
            int size = VarInt.read(buf);
            if (size < 1 || size > 4096) {
                throw new IllegalArgumentException("Invalid reward pool size: " + size);
            }
            List<EntryPayload> entries = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                entries.add(new EntryPayload(
                        VarInt.read(buf), buf.readUtf(), buf.readUtf(), buf.readUtf(), VarInt.read(buf),
                        VarInt.read(buf), VarInt.read(buf),
                        VarInt.read(buf), VarInt.read(buf), VarInt.read(buf), buf.readUtf(), buf.readUtf()
                ));
            }
            return new SaveConfigPoolPayload(level, entries, VarInt.read(buf), buf.readLong(), buf.readUtf(64));
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record EntryPayload(int originalIndex, String rewardType, String selectorType, String selectorValue,
                               int rewardValue, int weight,
                               int countMin, int countMax, int priceMin, int priceMax,
                               String componentsJson, String customDataJson) {
    }
}
