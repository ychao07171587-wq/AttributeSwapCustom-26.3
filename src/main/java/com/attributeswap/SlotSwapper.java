package com.attributeswap;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;

public class SlotSwapper {
    private static int pendingReturnSlot = -1;
    private static int returnDelayTicks = 0;

    public static void onAttack(MinecraftClient client) {
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        if (!cfg.isAnyEnabled()) return;

        PlayerEntity player = client.player;
        if (player == null) return;

        int primaryIndex = cfg.getActivePrimarySlot() - 1;
        int secondaryIndex = cfg.getActiveSecondarySlot() - 1;

        if (primaryIndex == secondaryIndex) return;

        int currentSlot = player.getInventory().getSelectedSlot();
        if (currentSlot != primaryIndex) return;

        player.getInventory().setSelectedSlot(secondaryIndex);
        pendingReturnSlot = primaryIndex;
        returnDelayTicks = 1;
    }

    public static void onClientTick(MinecraftClient client) {
        if (pendingReturnSlot < 0) return;

        if (returnDelayTicks > 0) {
            returnDelayTicks--;
            return;
        }

        PlayerEntity player = client.player;
        if (player != null) {
            player.getInventory().setSelectedSlot(pendingReturnSlot);
        }
        pendingReturnSlot = -1;
    }

    public static void reset() {
        pendingReturnSlot = -1;
        returnDelayTicks = 0;
    }
}