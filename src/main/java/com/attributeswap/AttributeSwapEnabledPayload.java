package com.attributeswap;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

public record AttributeSwapEnabledPayload(boolean enabled) implements CustomPayload {
    public static final CustomPayload.Id<AttributeSwapEnabledPayload> ID =
            new CustomPayload.Id<>(Identifier.of("attributeswap", "enabled"));

    public static final PacketCodec<RegistryByteBuf, AttributeSwapEnabledPayload> CODEC =
            PacketCodec.tuple(
                    PacketCodecs.BOOLEAN,
                    AttributeSwapEnabledPayload::enabled,
                    AttributeSwapEnabledPayload::new
            );

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}