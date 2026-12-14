package com.attributeswap;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class AttributeSwapServerMod implements ModInitializer {
    private static final Map<UUID, Boolean> ENABLED_PLAYERS = new ConcurrentHashMap<>();

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.playC2S().register(
                AttributeSwapEnabledPayload.ID,
                AttributeSwapEnabledPayload.CODEC
        );

        ServerPlayNetworking.registerGlobalReceiver(
                AttributeSwapEnabledPayload.ID,
                (payload, context) -> context.server().execute(() ->
                        ENABLED_PLAYERS.put(context.player().getUuid(), payload.enabled())
                )
        );

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                ENABLED_PLAYERS.remove(handler.player.getUuid())
        );
    }

    public static boolean isEnabledFor(UUID playerUuid) {
        return ENABLED_PLAYERS.getOrDefault(playerUuid, false);
    }
}