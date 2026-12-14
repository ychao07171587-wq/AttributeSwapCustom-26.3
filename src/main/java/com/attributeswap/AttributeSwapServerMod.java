package com.attributeswap;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class AttributeSwapServerMod implements ModInitializer {
    public static final Map<UUID, Boolean> ENABLED_PLAYERS = new ConcurrentHashMap<>();

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.serverboundPlay().register(
                AttributeSwapEnabledPayload.TYPE,
                AttributeSwapEnabledPayload.CODEC
        );

        ServerPlayNetworking.registerGlobalReceiver(
                AttributeSwapEnabledPayload.TYPE,
                (payload, context) -> context.server().execute(() ->
                        ENABLED_PLAYERS.put(context.player().getUUID(), payload.enabled())
                )
        );

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                ENABLED_PLAYERS.remove(handler.player.getUUID())
        );
    }
}
