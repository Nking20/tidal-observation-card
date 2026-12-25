package com.trs.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

public record OpenConfigScreenPayload(int level, List<EntryPayload> entries, List<InventoryItemPayload> inventoryItems,
                                      String status, int scrollOffset, int selectedEntryIndex, String revision)  {


    public static final PayloadCodec<OpenConfigScreenPayload> STREAM_CODEC = new PayloadCodec<>() {
        @Override
        public void encode(FriendlyByteBuf buf, OpenConfigScreenPayload value) {
            buf.writeVarInt(value.level());
            buf.writeVarInt(value.entries().size());
            for (EntryPayload entry : value.entries()) {
                buf.writeVarInt(entry.index());
                buf.writeUtf(entry.rewardType());
                buf.writeUtf(entry.selectorType());
                buf.writeUtf(entry.selectorValue());
                buf.writeVarInt(entry.rewardValue());
                buf.writeVarInt(entry.weight());
                buf.writeVarInt(entry.countMin());
                buf.writeVarInt(entry.countMax());
                buf.writeVarInt(entry.priceMin());
                buf.writeVarInt(entry.priceMax());
                buf.writeBoolean(entry.advanced());
                buf.writeUtf(entry.componentsJson() == null ? "" : entry.componentsJson());
                buf.writeUtf(entry.customDataJson() == null ? "" : entry.customDataJson());
            }
            buf.writeVarInt(value.inventoryItems().size());
            for (InventoryItemPayload item : value.inventoryItems()) {
                buf.writeVarInt(item.slotIndex());
                buf.writeUtf(item.itemId());
                buf.writeUtf(item.displayName());
                buf.writeVarInt(item.count());
                buf.writeUtf(item.componentsJson() == null ? "" : item.componentsJson());
                buf.writeUtf(item.customDataJson() == null ? "" : item.customDataJson());
            }
            buf.writeUtf(value.status() == null ? "" : value.status());
            buf.writeVarInt(value.scrollOffset());
            buf.writeVarInt(value.selectedEntryIndex());
            buf.writeUtf(value.revision(), 64);
        }

        @Override
        public OpenConfigScreenPayload decode(FriendlyByteBuf buf) {
            int level = buf.readVarInt();
            int size = buf.readVarInt();
            if (size < 0 || size > 4096) throw new IllegalArgumentException("Invalid editor pool size");
            List<EntryPayload> entries = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                entries.add(new EntryPayload(
                        buf.readVarInt(),
                        buf.readUtf(),
                        buf.readUtf(),
                        buf.readUtf(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readBoolean(),
                        buf.readUtf(),
                        buf.readUtf()
                ));
            }
            int inventorySize = buf.readVarInt();
            if (inventorySize < 0 || inventorySize > 256) throw new IllegalArgumentException("Invalid inventory size");
            List<InventoryItemPayload> inventoryItems = new ArrayList<>(inventorySize);
            for (int i = 0; i < inventorySize; i++) {
                inventoryItems.add(new InventoryItemPayload(buf.readVarInt(), buf.readUtf(), buf.readUtf(), buf.readVarInt(), buf.readUtf(), buf.readUtf()));
            }
            return new OpenConfigScreenPayload(level, entries, inventoryItems, buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(64));
        }
    };


    public record EntryPayload(int index, String rewardType, String selectorType, String selectorValue, int rewardValue,
                               int weight, int countMin,
                               int countMax, int priceMin, int priceMax, boolean advanced,
                               String componentsJson, String customDataJson) {
    }

    public record InventoryItemPayload(int slotIndex, String itemId, String displayName, int count, String componentsJson, String customDataJson) {
    }
}
