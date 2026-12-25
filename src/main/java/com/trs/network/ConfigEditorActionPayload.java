package com.trs.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public record ConfigEditorActionPayload(int action, int level, int entryIndex, String selectorType, String selectorValue,
                                        int weight, int countMin, int countMax, int priceMin,
                                        int priceMax, int scrollOffset, int selectedEntryIndex, String componentsJson,
                                        String customDataJson)  {
    public static final int ACTION_SELECT_LEVEL = 0;
    public static final int ACTION_SAVE = 1;
    public static final int ACTION_DELETE = 2;
    public static final int ACTION_COPY = 3;
    public static final int ACTION_ADD_BLANK = 4;
    public static final int ACTION_ADD_MAIN_HAND = 5;
    public static final int ACTION_RELOAD = 6;


    public static final PayloadCodec<ConfigEditorActionPayload> STREAM_CODEC = new PayloadCodec<>() {
        @Override
        public void encode(FriendlyByteBuf buf, ConfigEditorActionPayload value) {
            buf.writeVarInt(value.action());
            buf.writeVarInt(value.level());
            buf.writeVarInt(value.entryIndex());
            buf.writeUtf(value.selectorType() == null ? "" : value.selectorType());
            buf.writeUtf(value.selectorValue() == null ? "" : value.selectorValue());
            buf.writeVarInt(value.weight());
            buf.writeVarInt(value.countMin());
            buf.writeVarInt(value.countMax());
            buf.writeVarInt(value.priceMin());
            buf.writeVarInt(value.priceMax());
            buf.writeVarInt(value.scrollOffset());
            buf.writeVarInt(value.selectedEntryIndex());
            buf.writeUtf(value.componentsJson() == null ? "" : value.componentsJson());
            buf.writeUtf(value.customDataJson() == null ? "" : value.customDataJson());
        }

        @Override
        public ConfigEditorActionPayload decode(FriendlyByteBuf buf) {
            return new ConfigEditorActionPayload(
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readUtf(),
                    buf.readUtf()
            );
        }
    };

}
