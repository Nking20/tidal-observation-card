package com.trs.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/** Submits one reward-pool level as a single validated editor transaction. */
public record SaveConfigPoolPayload(int level, List<EntryPayload> entries, int selectedPosition, long requestId, String expectedRevision)
         {


    public static final PayloadCodec<SaveConfigPoolPayload> STREAM_CODEC = new PayloadCodec<>() {
        @Override
        public void encode(FriendlyByteBuf buf, SaveConfigPoolPayload value) {
            buf.writeVarInt(value.level());
            buf.writeVarInt(value.entries().size());
            for (EntryPayload entry : value.entries()) {
                buf.writeVarInt(entry.originalIndex());
                buf.writeUtf(entry.rewardType());
                buf.writeUtf(entry.selectorType());
                buf.writeUtf(entry.selectorValue());
                buf.writeVarInt(entry.rewardValue());
                buf.writeVarInt(entry.weight());
                buf.writeVarInt(entry.countMin());
                buf.writeVarInt(entry.countMax());
                buf.writeVarInt(entry.priceMin());
                buf.writeVarInt(entry.priceMax());
                buf.writeUtf(entry.componentsJson());
                buf.writeUtf(entry.customDataJson());
            }
            buf.writeVarInt(value.selectedPosition());
            buf.writeLong(value.requestId());
            buf.writeUtf(value.expectedRevision(), 64);
        }

        @Override
        public SaveConfigPoolPayload decode(FriendlyByteBuf buf) {
            int level = buf.readVarInt();
            int size = buf.readVarInt();
            if (size < 1 || size > 4096) {
                throw new IllegalArgumentException("Invalid reward pool size: " + size);
            }
            List<EntryPayload> entries = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                entries.add(new EntryPayload(
                        buf.readVarInt(), buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readVarInt(),
                        buf.readVarInt(), buf.readVarInt(),
                        buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(), buf.readUtf()
                ));
            }
            return new SaveConfigPoolPayload(level, entries, buf.readVarInt(), buf.readLong(), buf.readUtf(64));
        }
    };


    public record EntryPayload(int originalIndex, String rewardType, String selectorType, String selectorValue,
                               int rewardValue, int weight,
                               int countMin, int countMax, int priceMin, int priceMax,
                               String componentsJson, String customDataJson) {
    }
}
