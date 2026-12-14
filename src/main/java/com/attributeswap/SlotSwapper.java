package com.attributeswap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;

public class SlotSwapper {
    public static void swapSlots(int slotA, int slotB) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        MultiPlayerGameMode gameMode = client.gameMode;
        if (player == null || gameMode == null) return;

        int containerId = player.inventoryMenu.containerId;
        if (slotA >= 0 && slotA < 9 && slotB >= 0 && slotB < 9) {
            gameMode.handleContainerInput(containerId, slotA + 36, slotB, ContainerInput.SWAP, player);
        } else if (slotA >= 9 && slotA < 36 && slotB >= 0 && slotB < 9) {
            gameMode.handleContainerInput(containerId, slotA, slotB, ContainerInput.SWAP, player);
        } else if (slotA >= 0 && slotA < 9 && slotB >= 9 && slotB < 36) {
            gameMode.handleContainerInput(containerId, slotB, slotA, ContainerInput.SWAP, player);
        }
    }

    public static void swapWithHotbar(int targetSlot) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        if (player == null) return;

        Inventory inv = player.getInventory();
        int currentHotbar = inv.getSelectedSlot();
        if (targetSlot == currentHotbar) return;

        swapSlots(currentHotbar, targetSlot);
    }
}
