package com.trs.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

public record OpenHistoryPayload(List<Entry> entries)  {


    public static final PayloadCodec<OpenHistoryPayload> STREAM_CODEC = new PayloadCodec<>() {
        @Override
        public void encode(FriendlyByteBuf buf, OpenHistoryPayload payload) {
            buf.writeVarInt(payload.entries().size());
            for (Entry entry : payload.entries()) {
                buf.writeVarInt(entry.action());
                buf.writeLong(entry.timestamp());
                buf.writeVarInt(entry.level());
                buf.writeNbt(entry.primaryItemTag());
                buf.writeVarInt(entry.primaryCount());
                buf.writeNbt(entry.secondaryItemTag());
                buf.writeVarInt(entry.secondaryCount());
                buf.writeVarInt(entry.detailA());
                buf.writeVarInt(entry.detailB());
                buf.writeUtf(entry.rewardType(), 32);
            }
        }

        @Override
        public OpenHistoryPayload decode(FriendlyByteBuf buf) {
            int size = buf.readVarInt();
            if (size < 0 || size > 100) throw new IllegalArgumentException("Invalid history size");
            List<Entry> entries = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                entries.add(new Entry(buf.readVarInt(), buf.readLong(), buf.readVarInt(), PayloadCodec.readTag(buf),
                        buf.readVarInt(), PayloadCodec.readTag(buf), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(32)));
            }
            return new OpenHistoryPayload(entries);
        }
    };


    public record Entry(int action, long timestamp, int level,
                        CompoundTag primaryItemTag, int primaryCount,
                        CompoundTag secondaryItemTag, int secondaryCount,
                        int detailA, int detailB, String rewardType) {
    }
}
