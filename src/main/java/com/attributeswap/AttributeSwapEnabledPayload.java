package com.attributeswap;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record AttributeSwapEnabledPayload(boolean enabled) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<AttributeSwapEnabledPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("attributeswap", "enabled"));

    public static final StreamCodec<FriendlyByteBuf, AttributeSwapEnabledPayload> CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.BOOL,
                    AttributeSwapEnabledPayload::enabled,
                    AttributeSwapEnabledPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
