package com.trs.network;

import com.trs.config.EditableConfigFile;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public final class ConfigFilePayloads {
    private ConfigFilePayloads() {}

    public record Request(int file, long requestId, String revision, String text) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "config_file_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Request::file,
                ByteBufCodecs.VAR_LONG, Request::requestId,
                ByteBufCodecs.stringUtf8(64), Request::revision,
                ByteBufCodecs.stringUtf8(EditableConfigFile.MAX_TEXT), Request::text,
                Request::new);

        @Override
        public Type<Request> type() { return TYPE; }
    }

    public record Result(int file, long requestId, String fileName, String revision, String text,
                         String error) implements CustomPacketPayload {
        public static final Type<Result> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "config_file_result"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Result> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Result::file,
                ByteBufCodecs.VAR_LONG, Result::requestId,
                ByteBufCodecs.stringUtf8(64), Result::fileName,
                ByteBufCodecs.stringUtf8(64), Result::revision,
                ByteBufCodecs.stringUtf8(EditableConfigFile.MAX_TEXT), Result::text,
                ByteBufCodecs.stringUtf8(512), Result::error,
                Result::new);

        @Override
        public Type<Result> type() { return TYPE; }
    }
}
