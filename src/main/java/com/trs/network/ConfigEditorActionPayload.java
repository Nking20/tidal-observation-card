package com.trs.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ConfigEditorActionPayload(int action, int level, int entryIndex, String selectorType, String selectorValue,
                                        int weight, int countMin, int countMax, int priceMin,
                                        int priceMax, int scrollOffset, int selectedEntryIndex, String componentsJson,
                                        String customDataJson) implements CustomPacketPayload {
    public static final int ACTION_SELECT_LEVEL = 0;
    public static final int ACTION_SAVE = 1;
    public static final int ACTION_DELETE = 2;
    public static final int ACTION_COPY = 3;
    public static final int ACTION_ADD_BLANK = 4;
    public static final int ACTION_ADD_MAIN_HAND = 5;
    public static final int ACTION_RELOAD = 6;

    public static final Type<ConfigEditorActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "config_editor_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ConfigEditorActionPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public void encode(RegistryFriendlyByteBuf buf, ConfigEditorActionPayload value) {
            VarInt.write(buf, value.action());
            VarInt.write(buf, value.level());
            VarInt.write(buf, value.entryIndex());
            buf.writeUtf(value.selectorType() == null ? "" : value.selectorType());
            buf.writeUtf(value.selectorValue() == null ? "" : value.selectorValue());
            VarInt.write(buf, value.weight());
            VarInt.write(buf, value.countMin());
            VarInt.write(buf, value.countMax());
            VarInt.write(buf, value.priceMin());
            VarInt.write(buf, value.priceMax());
            VarInt.write(buf, value.scrollOffset());
            VarInt.write(buf, value.selectedEntryIndex());
            buf.writeUtf(value.componentsJson() == null ? "" : value.componentsJson());
            buf.writeUtf(value.customDataJson() == null ? "" : value.customDataJson());
        }

        @Override
        public ConfigEditorActionPayload decode(RegistryFriendlyByteBuf buf) {
            return new ConfigEditorActionPayload(
                    VarInt.read(buf),
                    VarInt.read(buf),
                    VarInt.read(buf),
                    buf.readUtf(),
                    buf.readUtf(),
                    VarInt.read(buf),
                    VarInt.read(buf),
                    VarInt.read(buf),
                    VarInt.read(buf),
                    VarInt.read(buf),
                    VarInt.read(buf),
                    VarInt.read(buf),
                    buf.readUtf(),
                    buf.readUtf()
            );
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
