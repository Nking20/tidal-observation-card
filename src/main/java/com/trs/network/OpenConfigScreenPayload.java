package com.trs.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

public record OpenConfigScreenPayload(int level, List<EntryPayload> entries, List<InventoryItemPayload> inventoryItems,
                                      String status, int scrollOffset, int selectedEntryIndex, String revision) implements CustomPacketPayload {
    public static final Type<OpenConfigScreenPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "open_config_screen"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenConfigScreenPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public void encode(RegistryFriendlyByteBuf buf, OpenConfigScreenPayload value) {
            VarInt.write(buf, value.level());
            VarInt.write(buf, value.entries().size());
            for (EntryPayload entry : value.entries()) {
                VarInt.write(buf, entry.index());
                buf.writeUtf(entry.rewardType());
                buf.writeUtf(entry.selectorType());
                buf.writeUtf(entry.selectorValue());
                VarInt.write(buf, entry.rewardValue());
                VarInt.write(buf, entry.weight());
                VarInt.write(buf, entry.countMin());
                VarInt.write(buf, entry.countMax());
                VarInt.write(buf, entry.priceMin());
                VarInt.write(buf, entry.priceMax());
                buf.writeBoolean(entry.advanced());
                buf.writeUtf(entry.componentsJson() == null ? "" : entry.componentsJson());
                buf.writeUtf(entry.customDataJson() == null ? "" : entry.customDataJson());
            }
            VarInt.write(buf, value.inventoryItems().size());
            for (InventoryItemPayload item : value.inventoryItems()) {
                VarInt.write(buf, item.slotIndex());
                buf.writeUtf(item.itemId());
                buf.writeUtf(item.displayName());
                VarInt.write(buf, item.count());
                buf.writeUtf(item.componentsJson() == null ? "" : item.componentsJson());
                buf.writeUtf(item.customDataJson() == null ? "" : item.customDataJson());
            }
            buf.writeUtf(value.status() == null ? "" : value.status());
            VarInt.write(buf, value.scrollOffset());
            VarInt.write(buf, value.selectedEntryIndex());
            buf.writeUtf(value.revision(), 64);
        }

        @Override
        public OpenConfigScreenPayload decode(RegistryFriendlyByteBuf buf) {
            int level = VarInt.read(buf);
            int size = VarInt.read(buf);
            if (size < 0 || size > 4096) throw new IllegalArgumentException("Invalid editor pool size");
            List<EntryPayload> entries = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                entries.add(new EntryPayload(
                        VarInt.read(buf),
                        buf.readUtf(),
                        buf.readUtf(),
                        buf.readUtf(),
                        VarInt.read(buf),
                        VarInt.read(buf),
                        VarInt.read(buf),
                        VarInt.read(buf),
                        VarInt.read(buf),
                        VarInt.read(buf),
                        buf.readBoolean(),
                        buf.readUtf(),
                        buf.readUtf()
                ));
            }
            int inventorySize = VarInt.read(buf);
            if (inventorySize < 0 || inventorySize > 256) throw new IllegalArgumentException("Invalid inventory size");
            List<InventoryItemPayload> inventoryItems = new ArrayList<>(inventorySize);
            for (int i = 0; i < inventorySize; i++) {
                inventoryItems.add(new InventoryItemPayload(VarInt.read(buf), buf.readUtf(), buf.readUtf(), VarInt.read(buf), buf.readUtf(), buf.readUtf()));
            }
            return new OpenConfigScreenPayload(level, entries, inventoryItems, buf.readUtf(), VarInt.read(buf), VarInt.read(buf), buf.readUtf(64));
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record EntryPayload(int index, String rewardType, String selectorType, String selectorValue, int rewardValue,
                               int weight, int countMin,
                               int countMax, int priceMin, int priceMax, boolean advanced,
                               String componentsJson, String customDataJson) {
    }

    public record InventoryItemPayload(int slotIndex, String itemId, String displayName, int count, String componentsJson, String customDataJson) {
    }
}
