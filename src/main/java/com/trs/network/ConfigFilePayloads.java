package com.trs.network;

import com.trs.config.EditableConfigFile;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public final class ConfigFilePayloads {
    private ConfigFilePayloads() {}

    public record Request(int file, long requestId, String revision, String text)  {

        public static final PayloadCodec<Request> CODEC = new PayloadCodec<>() {
        public void encode(FriendlyByteBuf buf, Request value) {
            buf.writeVarInt(value.file());
            buf.writeVarLong(value.requestId());
            buf.writeUtf(value.revision(), 64);
            buf.writeUtf(value.text(), EditableConfigFile.MAX_TEXT);
        }
        public Request decode(FriendlyByteBuf buf) {
            return new Request(buf.readVarInt(), buf.readVarLong(), buf.readUtf(64), buf.readUtf(EditableConfigFile.MAX_TEXT));
        }
    };

    }

    public record Result(int file, long requestId, String fileName, String revision, String text,
                         String error)  {

        public static final PayloadCodec<Result> CODEC = new PayloadCodec<>() {
        public void encode(FriendlyByteBuf buf, Result value) {
            buf.writeVarInt(value.file());
            buf.writeVarLong(value.requestId());
            buf.writeUtf(value.fileName(), 64);
            buf.writeUtf(value.revision(), 64);
            buf.writeUtf(value.text(), EditableConfigFile.MAX_TEXT);
            buf.writeUtf(value.error(), 512);
        }
        public Result decode(FriendlyByteBuf buf) {
            return new Result(buf.readVarInt(), buf.readVarLong(), buf.readUtf(64), buf.readUtf(64), buf.readUtf(EditableConfigFile.MAX_TEXT), buf.readUtf(512));
        }
    };

    }
}
