package com.attributeswap;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.entity.player.Inventory;

public class SlotSwapper {
    public static void swapWithHotbar(int targetHotbarSlot) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.getConnection() == null) {
            return;
        }
        if (targetHotbarSlot < 0 || targetHotbarSlot > 8) {
            return;
        }

        Inventory inv = client.player.getInventory();
        if (inv.getSelectedSlot() != targetHotbarSlot) {
            inv.setSelectedSlot(targetHotbarSlot);
            client.getConnection().send(new ServerboundSetCarriedItemPacket(targetHotbarSlot));
        }
    }
}
