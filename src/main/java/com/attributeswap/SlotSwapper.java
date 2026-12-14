package com.attributeswap;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.entity.player.Inventory;

public class SlotSwapper {
    /**
     * 只切换快捷栏高亮选中框（0-8）并通知服务器，绝不搬动物品位置
     */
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
