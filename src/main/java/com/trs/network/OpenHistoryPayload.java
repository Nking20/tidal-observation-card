package com.trs.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.VarInt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

public record OpenHistoryPayload(List<Entry> entries) implements CustomPacketPayload {
    public static final Type<OpenHistoryPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "open_history"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenHistoryPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public void encode(RegistryFriendlyByteBuf buf, OpenHistoryPayload payload) {
            VarInt.write(buf, payload.entries().size());
            for (Entry entry : payload.entries()) {
                VarInt.write(buf, entry.action());
                buf.writeLong(entry.timestamp());
                VarInt.write(buf, entry.level());
                ByteBufCodecs.COMPOUND_TAG.encode(buf, entry.primaryItemTag());
                VarInt.write(buf, entry.primaryCount());
                ByteBufCodecs.COMPOUND_TAG.encode(buf, entry.secondaryItemTag());
                VarInt.write(buf, entry.secondaryCount());
                VarInt.write(buf, entry.detailA());
                VarInt.write(buf, entry.detailB());
                buf.writeUtf(entry.rewardType(), 32);
            }
        }

        @Override
        public OpenHistoryPayload decode(RegistryFriendlyByteBuf buf) {
            int size = VarInt.read(buf);
            if (size < 0 || size > 100) throw new IllegalArgumentException("Invalid history size");
            List<Entry> entries = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                entries.add(new Entry(VarInt.read(buf), buf.readLong(), VarInt.read(buf), ByteBufCodecs.COMPOUND_TAG.decode(buf),
                        VarInt.read(buf), ByteBufCodecs.COMPOUND_TAG.decode(buf), VarInt.read(buf), VarInt.read(buf), VarInt.read(buf), buf.readUtf(32)));
            }
            return new OpenHistoryPayload(entries);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record Entry(int action, long timestamp, int level,
                        CompoundTag primaryItemTag, int primaryCount,
                        CompoundTag secondaryItemTag, int secondaryCount,
                        int detailA, int detailB, String rewardType) {
    }
}
