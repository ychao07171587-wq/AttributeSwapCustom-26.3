package com.attributeswap;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.util.function.Predicate;

public class AttributeSwapMod implements ClientModInitializer {
    private static KeyMapping toggleKey1;
    private static KeyMapping toggleKey2;
    private static KeyMapping toggleKey3;
    private static KeyMapping toggleKey4;
    private static KeyMapping autoTntCartKey;
    private static KeyMapping emergencySupplyKey;

    private static int comboStage = 0;
    private static int stageTimer = 0;
    private static int attackSlot = -1;
    private static int returnSlot = -1;
    private static boolean wasAttackDown = false;

    private static boolean wasUseDown = false;
    private static int pearlDoubleClickTimer = 0;
    private static boolean pendingWindChargeUse = false;
    private static final int DOUBLE_CLICK_WINDOW_TICKS = 12;

    private static int tntCartStage = 0;
    private static int tntStageTimer = 0;
    private static int tntOriginalSlot = -1;

    private static boolean wasHoldingBowUse = false;
    private static int bowHoldTicks = 0;

    private static boolean wasFallFlying = false;
    private static boolean pendingChestplateRestoreOnLand = false;

    // ===== 智能应急补给状态（0=未激活, 1=正在回血吃食物, 2=正在丢经验瓶修装备） =====
    private static int supplyMode = 0;
    private static int supplyOriginalHotbarSlot = -1;
    private static int supplyTargetHotbarSlot = -1;
    private static int supplySwappedBackpackSlot = -1;
    private static int alertCooldownTicks = 0;

    private static Method cachedContainerClickMethod = null;

    @Override
    public void onInitializeClient() {
        AttributeSwapConfig.load();
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;

        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("attributeswap", "main")
        );

        toggleKey1 = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.toggle1", InputConstants.Type.KEYBOARD, cfg.key1, category
        ));
        toggleKey2 = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.toggle2", InputConstants.Type.KEYBOARD, cfg.key2, category
        ));
        toggleKey3 = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.toggle3", InputConstants.Type.KEYBOARD, cfg.key3, category
        ));
        toggleKey4 = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.toggle4", InputConstants.Type.KEYBOARD, cfg.key4, category
        ));
        autoTntCartKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.autotntcart", InputConstants.Type.KEYBOARD, InputConstants.KEY_V, category
        ));
        emergencySupplyKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.emergencysupply", InputConstants.Type.KEYBOARD, cfg.emergencyKey, category
        ));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            syncKeyMappingsFromConfig();
            sendEnabledState();
            resetEmergencySupplyState();
        });

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (client.player != null && client.mouseHandler.isMouseGrabbed()) {
                boolean attackDown = client.options.keyAttack.isDown();
                if (attackDown && !wasAttackDown && comboStage == 0) {
                    tryStartCombo(client);
                }
                wasAttackDown = attackDown;

                boolean useDown = client.options.keyUse.isDown();
                if (useDown && !wasUseDown) {
                    handlePearlDoubleRightClick(client);
                }
                wasUseDown = useDown;
            } else {
                wasAttackDown = false;
                wasUseDown = false;
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey1.consumeClick()) {
                boolean nextState = !cfg.enabled1;
                cfg.enabled1 = nextState;
                if (nextState) { cfg.enabled2 = false; cfg.enabled3 = false; }
                boolean equipped = nextState && autoEquipForCombatPreset(client, 1);
                if (nextState && !isPresetElytraMode(cfg.name1)) {
                    pendingChestplateRestoreOnLand = true;
                }
                onPresetToggled(client, cfg.name1, cfg.enabled1, true, equipped);
            }
            while (toggleKey2.consumeClick()) {
                boolean nextState = !cfg.enabled2;
                cfg.enabled2 = nextState;
                if (nextState) { cfg.enabled1 = false; cfg.enabled3 = false; }
                boolean equipped = nextState && autoEquipForCombatPreset(client, 2);
                if (nextState && !isPresetElytraMode(cfg.name2)) {
                    pendingChestplateRestoreOnLand = true;
                }
                onPresetToggled(client, cfg.name2, cfg.enabled2, true, equipped);
            }
            while (toggleKey3.consumeClick()) {
                boolean nextState = !cfg.enabled3;
                cfg.enabled3 = nextState;
                if (nextState) { cfg.enabled1 = false; cfg.enabled2 = false; }
                boolean equipped = nextState && autoEquipForCombatPreset(client, 3);
                if (nextState && !isPresetElytraMode(cfg.name3)) {
                    pendingChestplateRestoreOnLand = true;
                }
                onPresetToggled(client, cfg.name3, cfg.enabled3, true, equipped);
            }
            while (toggleKey4.consumeClick()) {
                cfg.enabled4 = !cfg.enabled4;
                boolean equipped = cfg.enabled4 && autoEquipForInstaCart(client);
                if (cfg.enabled4) {
                    pendingChestplateRestoreOnLand = true;
                }
                onPresetToggled(client, cfg.name4, cfg.enabled4, false, equipped);
            }

            while (autoTntCartKey.consumeClick()) {
                if (client.player != null && client.mouseHandler.isMouseGrabbed() && tntCartStage == 0) {
                    if (client.hitResult instanceof BlockHitResult blockHit && client.hitResult.getType() == HitResult.Type.BLOCK) {
                        executeInstaCart(client, blockHit, false);
                    }
                }
            }

            while (emergencySupplyKey.consumeClick()) {
                if (client.player != null && client.mouseHandler.isMouseGrabbed()) {
                    onEmergencySupplyKeyPressed(client);
                }
            }

            if (client.player == null) {
                resetCombo();
                resetTntCartState();
                resetEmergencySupplyState();
                pearlDoubleClickTimer = 0;
                pendingWindChargeUse = false;
                wasHoldingBowUse = false;
                bowHoldTicks = 0;
                wasFallFlying = false;
                pendingChestplateRestoreOnLand = false;
                return;
            }

            tickEmergencyAlertAndSupply(client);
            checkAutoChestplateOnGround(client);
            checkBowReleaseTrigger(client);
            tickNaturalReturn(client);

            if (pearlDoubleClickTimer > 0) pearlDoubleClickTimer--;

            if (pendingWindChargeUse) {
                pendingWindChargeUse = false;
                if (client.player.getMainHandItem().is(Items.WIND_CHARGE) && client.gameMode != null) {
                    client.gameMode.useItem(client.player, InteractionHand.MAIN_HAND);
                }
            }

            if (comboStage == 1) {
                if (stageTimer > 0) stageTimer--;
                if (stageTimer <= 0) {
                    if (attackSlot >= 0) syncSlotToServer(client, attackSlot);
                    performRealAttack(client);
                    int holdTicks = Math.max(1, cfg.postAttackHoldTicks);
                    if (returnSlot >= 0 && returnSlot != attackSlot) {
                        comboStage = 2;
                        stageTimer = holdTicks;
                    } else {
                        resetCombo();
                    }
                }
            } else if (comboStage == 3) {
                if (stageTimer > 0) stageTimer--;
                if (stageTimer <= 0) {
                    if (returnSlot >= 0) {
                        syncSlotToServer(client, returnSlot);
                        if (client.player.getInventory().getItem(returnSlot).is(Items.MACE)) {
                            performRealAttack(client);
                        }
                    }
                    resetCombo();
                }
            } else if (comboStage == 2) {
                if (stageTimer > 0) stageTimer--;
                if (stageTimer <= 0) {
                    if (returnSlot >= 0) syncSlotToServer(client, returnSlot);
                    resetCombo();
                }
            }
        });
    }

    // =========================================================================
    //  智能低耐久 / 残血预警（仅屏幕中央上方提醒） + 单击热键切食物/经验瓶与自动还原
    // =========================================================================

    private void tickEmergencyAlertAndSupply(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return;
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;

        // 1. 如果当前正处于应急补给模式（吃食物或丢经验瓶），持续监测是否已完成恢复或用完材料
        if (supplyMode == 1) {
            // 食物回血模式：血量回满（>= 96% 最大生命值）或身上已无目标食物时，自动归位
            boolean healthFull = player.getHealth() >= player.getMaxHealth() - 0.5f;
            boolean hasAnyFoodLeft = hasAnyEmergencyFood(player);
            if (healthFull || !hasAnyFoodLeft) {
                restoreAfterEmergencySupply(client, healthFull ? "§a血量已回满，已自动切回原装备" : "§e食物已用完，已自动切回原装备");
            }
            return;
        } else if (supplyMode == 2) {
            // 经验瓶修甲模式：所有装备均已恢复到健康耐久比例（默认 65%）或经验瓶全部用完时，自动归位
            boolean armorHealthy = areAllEquipmentsAbovePercent(player, cfg.healthyDurabilityPercent);
            boolean hasXpLeft = hasAnyItem(player, s -> s.is(Items.EXPERIENCE_BOTTLE));
            if (armorHealthy || !hasXpLeft) {
                restoreAfterEmergencySupply(client,
                        armorHealthy
                                ? "§a装备耐久已恢复至 " + cfg.healthyDurabilityPercent + "%+，已自动切回原装备"
                                : "§e经验瓶已用完，已自动切回原装备");
            }
            return;
        }

        // 2. 未触发补给时，仅做屏幕中央上方（Overlay）警报提示，绝不主动切手
        if (!cfg.emergencyAlertEnabled) return;

        if (alertCooldownTicks > 0) {
            alertCooldownTicks--;
            return;
        }

        String keyName = InputConstants.Type.KEYBOARD.getOrCreate(cfg.emergencyKey).getDisplayName().getString().toUpperCase();
        boolean isLowHealth = player.getHealth() <= cfg.lowHealthHearts * 2.0f;
        LowDurabilityInfo lowGear = findLowestDurabilityGear(player, cfg.lowDurabilityPercent);

        if (isLowHealth && lowGear != null) {
            float hearts = player.getHealth() / 2.0f;
            player.sendOverlayMessage(Component.literal(
                    String.format("§c§l⚠ 残血(%.1f心) + %s 仅剩 %d%%！§e单击 [%s] 优先切食物回血",
                            hearts, lowGear.name, lowGear.percent, keyName)
            ));
            alertCooldownTicks = 18;
        } else if (isLowHealth) {
            float hearts = player.getHealth() / 2.0f;
            player.sendOverlayMessage(Component.literal(
                    String.format("§c§l⚠ 生命值过低 (%.1f 颗心)！§e单击 [%s] 切换食物回血", hearts, keyName)
            ));
            alertCooldownTicks = 18;
        } else if (lowGear != null) {
            player.sendOverlayMessage(Component.literal(
                    String.format("§c§l⚠ 装备快爆了: %s 仅剩 %d%% 耐久！§e单击 [%s] 切换经验瓶修补",
                            lowGear.name, lowGear.percent, keyName)
            ));
            alertCooldownTicks = 18;
        }
    }

    private void onEmergencySupplyKeyPressed(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null) return;
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;

        // 如果已经在补给模式中再次按下热键，手动提前取消并还原原物品
        if (supplyMode != 0) {
            restoreAfterEmergencySupply(client, "§e已手动取消补给，切回原装备");
            return;
        }

        boolean isLowHealth = player.getHealth() <= cfg.lowHealthHearts * 2.0f;
        boolean needHealth = isLowHealth || player.getHealth() < player.getMaxHealth() - 1.0f;
        LowDurabilityInfo lowGear = findLowestDurabilityGear(player, cfg.lowDurabilityPercent);
        boolean needRepair = lowGear != null || !areAllEquipmentsAbovePercent(player, cfg.healthyDurabilityPercent);

        // 最高优先级：同时缺血和低耐久，或者处于残血状态 -> 优先切换食物（金苹果 > 金胡萝卜）
        if (isLowHealth || (needHealth && hasAnyEmergencyFood(player) && lowGear == null)) {
            if (activateSupplyItem(client, 1, "食物")) {
                return;
            }
        }

        // 第二优先级：护甲/装备耐久低 -> 切换经验瓶
        if (needRepair) {
            if (activateSupplyItem(client, 2, "经验瓶")) {
                return;
            }
        }

        // 兜底：如果血不满但没低耐久，也允许按热键快速切食物
        if (needHealth && activateSupplyItem(client, 1, "食物")) {
            return;
        }

        player.sendOverlayMessage(Component.literal("§7[应急补给] 当前状态健康或背包无可用补给品"));
    }

    /**
     * 激活补给物品：
     * - 食物模式 (mode=1) 严格按优先级查找：附魔金苹果 -> 普通金苹果 -> 金胡萝卜
     * - 经验瓶模式 (mode=2) 查找：经验瓶 (Experience Bottle)
     * 优先在快捷栏 1-9 直接选中（不动背包）；若快捷栏没有，则从背包换入目标热键格并切过去。
     */
    private boolean activateSupplyItem(Minecraft client, int targetMode, String label) {
        LocalPlayer player = client.player;
        if (player == null) return false;
        Inventory inv = player.getInventory();
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;

        int foundHotbarSlot = -1;
        int foundBackpackSlot = -1;

        if (targetMode == 1) {
            // 食物优先级 1：附魔金苹果 / 普通金苹果
            foundHotbarSlot = findInHotbar(inv, s -> s.is(Items.ENCHANTED_GOLDEN_APPLE) || s.is(Items.GOLDEN_APPLE));
            if (foundHotbarSlot < 0) {
                foundBackpackSlot = findInBackpack(inv, s -> s.is(Items.ENCHANTED_GOLDEN_APPLE) || s.is(Items.GOLDEN_APPLE));
            }
            // 食物优先级 2：金胡萝卜
            if (foundHotbarSlot < 0 && foundBackpackSlot < 0) {
                foundHotbarSlot = findInHotbar(inv, s -> s.is(Items.GOLDEN_CARROT));
                if (foundHotbarSlot < 0) {
                    foundBackpackSlot = findInBackpack(inv, s -> s.is(Items.GOLDEN_CARROT));
                }
            }
        } else {
            // 经验瓶
            foundHotbarSlot = findInHotbar(inv, s -> s.is(Items.EXPERIENCE_BOTTLE));
            if (foundHotbarSlot < 0) {
                foundBackpackSlot = findInBackpack(inv, s -> s.is(Items.EXPERIENCE_BOTTLE));
            }
        }

        if (foundHotbarSlot < 0 && foundBackpackSlot < 0) {
            return false;
        }

        resetCombo();
        supplyOriginalHotbarSlot = inv.getSelectedSlot();
        supplyMode = targetMode;

        if (foundHotbarSlot >= 0) {
            // 快捷栏 1-9 已经有该物品，直接切换过去，不交换背包
            supplyTargetHotbarSlot = foundHotbarSlot;
            supplySwappedBackpackSlot = -1;
            syncSlotToServer(client, foundHotbarSlot);
            String itemName = inv.getItem(foundHotbarSlot).getHoverName().getString();
            player.sendOverlayMessage(Component.literal("§a[应急补给] §f已直接切至快捷栏 " + (foundHotbarSlot + 1) + " 格: §e" + itemName));
            return true;
        }

        // 快捷栏没有，从背包换入目标热键栏位
        int targetSlot = (cfg.supplyHotbarSlot >= 1 && cfg.supplyHotbarSlot <= 9)
                ? (cfg.supplyHotbarSlot - 1)
                : supplyOriginalHotbarSlot;

        swapBackpackAndHotbarSlot(client, foundBackpackSlot, targetSlot);
        supplyTargetHotbarSlot = targetSlot;
        supplySwappedBackpackSlot = foundBackpackSlot;
        syncSlotToServer(client, targetSlot);

        String itemName = inv.getItem(targetSlot).getHoverName().getString();
        player.sendOverlayMessage(Component.literal("§a[应急补给] §f已从背包调取 §e" + itemName + " §f至第 " + (targetSlot + 1) + " 格（完成后自动归位）"));
        return true;
    }

    private void restoreAfterEmergencySupply(Minecraft client, String tipMessage) {
        LocalPlayer player = client.player;
        if (player != null) {
            // 如果之前是从背包置换过来的，把热键格与原背包格换回原位
            if (supplySwappedBackpackSlot >= 0 && supplyTargetHotbarSlot >= 0) {
                swapBackpackAndHotbarSlot(client, supplySwappedBackpackSlot, supplyTargetHotbarSlot);
            }
            if (supplyOriginalHotbarSlot >= 0 && supplyOriginalHotbarSlot < 9) {
                syncSlotToServer(client, supplyOriginalHotbarSlot);
            }
            player.sendOverlayMessage(Component.literal(tipMessage));
        }
        resetEmergencySupplyState();
    }

    private static void resetEmergencySupplyState() {
        supplyMode = 0;
        supplyOriginalHotbarSlot = -1;
        supplyTargetHotbarSlot = -1;
        supplySwappedBackpackSlot = -1;
    }

    private void swapBackpackAndHotbarSlot(Minecraft client, int backpackSlot, int hotbarSlot) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null) return;
        int syncId = player.inventoryMenu.containerId;
        int hotbarContainerSlot = 36 + hotbarSlot;

        clickContainerSlot(client, syncId, backpackSlot, 0, ContainerInput.PICKUP);
        clickContainerSlot(client, syncId, hotbarContainerSlot, 0, ContainerInput.PICKUP);
        if (!player.inventoryMenu.getCarried().isEmpty()) {
            clickContainerSlot(client, syncId, backpackSlot, 0, ContainerInput.PICKUP);
        }
    }

    private int findInHotbar(Inventory inv, Predicate<ItemStack> matcher) {
        for (int i = 0; i < 9; i++) {
            if (matcher.test(inv.getItem(i))) return i;
        }
        return -1;
    }

    private int findInBackpack(Inventory inv, Predicate<ItemStack> matcher) {
        for (int i = 9; i < 36; i++) {
            if (matcher.test(inv.getItem(i))) return i;
        }
        return -1;
    }

    private boolean hasAnyItem(LocalPlayer player, Predicate<ItemStack> matcher) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < 36; i++) {
            if (matcher.test(inv.getItem(i))) return true;
        }
        return matcher.test(player.getOffhandItem());
    }

    private boolean hasAnyEmergencyFood(LocalPlayer player) {
        return hasAnyItem(player, s ->
                s.is(Items.ENCHANTED_GOLDEN_APPLE) || s.is(Items.GOLDEN_APPLE) || s.is(Items.GOLDEN_CARROT)
        );
    }

    private static class LowDurabilityInfo {
        final String name;
        final int percent;

        LowDurabilityInfo(String name, int percent) {
            this.name = name;
            this.percent = percent;
        }
    }

    private LowDurabilityInfo findLowestDurabilityGear(LocalPlayer player, int thresholdPercent) {
        EquipmentSlot[] slotsToCheck = new EquipmentSlot[]{
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET,
                EquipmentSlot.MAINHAND,
                EquipmentSlot.OFFHAND
        };

        LowDurabilityInfo lowest = null;
        for (EquipmentSlot slot : slotsToCheck) {
            ItemStack stack = player.getItemBySlot(slot);
            if (!stack.isEmpty() && stack.isDamageableItem()) {
                int max = stack.getMaxDamage();
                if (max > 0) {
                    int remaining = max - stack.getDamageValue();
                    int pct = (int) Math.floor((remaining * 100.0) / max);
                    if (pct <= thresholdPercent) {
                        if (lowest == null || pct < lowest.percent) {
                            lowest = new LowDurabilityInfo(stack.getHoverName().getString(), Math.max(0, pct));
                        }
                    }
                }
            }
        }
        return lowest;
    }

    private boolean areAllEquipmentsAbovePercent(LocalPlayer player, int healthyPercent) {
        EquipmentSlot[] slotsToCheck = new EquipmentSlot[]{
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET,
                EquipmentSlot.MAINHAND,
                EquipmentSlot.OFFHAND
        };

        for (EquipmentSlot slot : slotsToCheck) {
            ItemStack stack = player.getItemBySlot(slot);
            if (!stack.isEmpty() && stack.isDamageableItem()) {
                int max = stack.getMaxDamage();
                if (max > 0) {
                    int remaining = max - stack.getDamageValue();
                    int pct = (int) Math.floor((remaining * 100.0) / max);
                    if (pct < healthyPercent) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    // =========================================================================
    //  原有容器点击、自动胸甲、连招切装与瞬爆矿车逻辑
    // =========================================================================

    private void clickContainerSlot(Minecraft client, int syncId, int slotId, int button, ContainerInput inputType) {
        MultiPlayerGameMode gm = client.gameMode;
        LocalPlayer player = client.player;
        if (gm == null || player == null) return;
        try {
            if (cachedContainerClickMethod == null) {
                for (Method m : gm.getClass().getMethods()) {
                    Class<?>[] params = m.getParameterTypes();
                    if (params.length == 5
                            && params[0] == int.class
                            && params[1] == int.class
                            && params[2] == int.class
                            && params[3] == ContainerInput.class
                            && params[4].isAssignableFrom(LocalPlayer.class)) {
                        cachedContainerClickMethod = m;
                        break;
                    }
                }
            }
            if (cachedContainerClickMethod != null) {
                cachedContainerClickMethod.invoke(gm, syncId, slotId, button, inputType, player);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void checkAutoChestplateOnGround(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null) return;

        boolean currentlyFlying = player.isFallFlying();
        boolean onGround = player.onGround();

        if (wasFallFlying && !currentlyFlying && onGround) {
            if (!isActiveElytraPreset()) {
                pendingChestplateRestoreOnLand = true;
            }
        }
        wasFallFlying = currentlyFlying;

        if (!pendingChestplateRestoreOnLand) return;

        if (!onGround || currentlyFlying || !client.mouseHandler.isMouseGrabbed()) {
            return;
        }

        pendingChestplateRestoreOnLand = false;

        ItemStack chestEquipped = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!chestEquipped.is(Items.ELYTRA)) {
            return;
        }

        Inventory inv = player.getInventory();
        int chestplateInvSlot = -1;
        for (int i = 9; i < 36; i++) {
            if (isChestplateItem(inv.getItem(i))) {
                chestplateInvSlot = i;
                break;
            }
        }
        if (chestplateInvSlot < 0) {
            for (int i = 0; i < 9; i++) {
                if (isChestplateItem(inv.getItem(i))) {
                    chestplateInvSlot = i;
                    break;
                }
            }
        }

        if (chestplateInvSlot < 0) {
            return;
        }

        int syncId = player.inventoryMenu.containerId;
        int sourceContainerSlot = (chestplateInvSlot < 9) ? (36 + chestplateInvSlot) : chestplateInvSlot;
        int armorChestContainerSlot = 6;

        clickContainerSlot(client, syncId, sourceContainerSlot, 0, ContainerInput.PICKUP);
        clickContainerSlot(client, syncId, armorChestContainerSlot, 0, ContainerInput.PICKUP);
        if (!player.inventoryMenu.getCarried().isEmpty()) {
            clickContainerSlot(client, syncId, sourceContainerSlot, 0, ContainerInput.PICKUP);
        }

        player.sendOverlayMessage(Component.literal("§b[自动护甲] §a落地已自动换回胸甲"));
    }

    private boolean isActiveElytraPreset() {
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        if (cfg.enabled1 && isPresetElytraMode(cfg.name1)) return true;
        if (cfg.enabled2 && isPresetElytraMode(cfg.name2)) return true;
        if (cfg.enabled3 && isPresetElytraMode(cfg.name3)) return true;
        return false;
    }

    private boolean isPresetElytraMode(String presetName) {
        if (presetName == null) return false;
        String lower = presetName.toLowerCase();
        return lower.contains("elytra") || lower.contains("鞘翅") || lower.contains("护甲");
    }

    private boolean autoEquipForCombatPreset(Minecraft client, int presetIndex) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null || !client.mouseHandler.isMouseGrabbed()) return false;

        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        int slotA = -1, slotB = -1;
        String presetName = "";
        if (presetIndex == 1) {
            slotA = cfg.primarySlot1 - 1;
            slotB = cfg.secondarySlot1 - 1;
            presetName = cfg.name1;
        } else if (presetIndex == 2) {
            slotA = cfg.primarySlot2 - 1;
            slotB = cfg.secondarySlot2 - 1;
            presetName = cfg.name2;
        } else if (presetIndex == 3) {
            slotA = cfg.primarySlot3 - 1;
            slotB = cfg.secondarySlot3 - 1;
            presetName = cfg.name3;
        }

        if (slotA < 0 || slotA >= 9) return false;

        String lowerName = presetName == null ? "" : presetName.toLowerCase();
        boolean swappedAny = false;

        boolean isElytraMode = isPresetElytraMode(presetName);
        boolean wantSpearInA = lowerName.contains("spear") || lowerName.contains("矛") || presetIndex == 1;
        boolean wantMaceInB = lowerName.contains("mace") || lowerName.contains("锤") || presetIndex == 1 || presetIndex == 2;
        boolean wantWindInB = lowerName.contains("wind") || lowerName.contains("风");

        if (isElytraMode) {
            if (forceSwapIntoHotbar(client, slotA, this::isElytraOrChestplate)) swappedAny = true;
        } else if (wantSpearInA) {
            if (forceSwapIntoHotbar(client, slotA, this::isSpearItem)) {
                swappedAny = true;
            } else if (forceSwapIntoHotbar(client, slotA, s -> s.is(Items.MACE))) {
                swappedAny = true;
            }
        } else {
            if (forceSwapIntoHotbar(client, slotA, s -> s.is(Items.MACE))) {
                swappedAny = true;
            } else if (forceSwapIntoHotbar(client, slotA, this::isSwordOrAxe)) {
                swappedAny = true;
            }
        }

        if (slotB >= 0 && slotB < 9 && slotB != slotA) {
            if (wantWindInB) {
                if (forceSwapIntoHotbar(client, slotB, s -> s.is(Items.WIND_CHARGE))) swappedAny = true;
            } else if (wantMaceInB) {
                if (forceSwapIntoHotbar(client, slotB, s -> s.is(Items.MACE))) {
                    swappedAny = true;
                } else if (forceSwapIntoHotbar(client, slotB, s -> s.is(Items.WIND_CHARGE))) {
                    swappedAny = true;
                }
            } else if (isElytraMode) {
                if (forceSwapIntoHotbar(client, slotB, s -> s.is(Items.MACE))) swappedAny = true;
            } else {
                if (forceSwapIntoHotbar(client, slotB, s -> s.is(Items.WIND_CHARGE))) {
                    swappedAny = true;
                } else if (forceSwapIntoHotbar(client, slotB, this::isSwordOrAxe)) {
                    swappedAny = true;
                }
            }
        }

        return swappedAny;
    }

    private boolean autoEquipForInstaCart(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null || !client.mouseHandler.isMouseGrabbed()) return false;

        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean swappedAny = false;

        if (cfg.bowSlot4 >= 1 && cfg.bowSlot4 <= 9) {
            if (forceSwapIntoHotbar(client, cfg.bowSlot4 - 1, s -> s.is(Items.BOW))) {
                swappedAny = true;
            }
        }

        if (cfg.railSlot4 >= 1 && cfg.railSlot4 <= 9) {
            if (forceSwapIntoHotbar(client, cfg.railSlot4 - 1, this::isRailItem)) {
                swappedAny = true;
            }
        }

        if (cfg.tntCartSlot4 >= 1 && cfg.tntCartSlot4 <= 9) {
            if (forceSwapIntoHotbar(client, cfg.tntCartSlot4 - 1, s -> s.is(Items.TNT_MINECART))) {
                swappedAny = true;
            }
        }

        return swappedAny;
    }

    private boolean forceSwapIntoHotbar(Minecraft client, int targetHotbarSlot, Predicate<ItemStack> matcher) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null || targetHotbarSlot < 0 || targetHotbarSlot >= 9) {
            return false;
        }

        Inventory inv = player.getInventory();
        if (matcher.test(inv.getItem(targetHotbarSlot))) {
            return false;
        }

        int backpackSlot = -1;
        for (int i = 9; i < 36; i++) {
            if (matcher.test(inv.getItem(i))) {
                backpackSlot = i;
                break;
            }
        }
        if (backpackSlot < 0) {
            return false;
        }

        int syncId = player.inventoryMenu.containerId;
        int hotbarContainerSlot = 36 + targetHotbarSlot;

        clickContainerSlot(client, syncId, backpackSlot, 0, ContainerInput.PICKUP);
        clickContainerSlot(client, syncId, hotbarContainerSlot, 0, ContainerInput.PICKUP);
        if (!player.inventoryMenu.getCarried().isEmpty()) {
            clickContainerSlot(client, syncId, backpackSlot, 0, ContainerInput.PICKUP);
        }
        return true;
    }

    private boolean isChestplateItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id != null && id.getPath().endsWith("_chestplate");
    }

    private boolean isElytraOrChestplate(ItemStack stack) {
        return stack.is(Items.ELYTRA) || isChestplateItem(stack);
    }

    private boolean isSwordOrAxe(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null) return false;
        String path = id.getPath();
        return path.endsWith("_sword") || path.endsWith("_axe");
    }

    private boolean isRailItem(ItemStack stack) {
        return stack.is(Items.RAIL) || stack.is(Items.POWERED_RAIL)
                || stack.is(Items.DETECTOR_RAIL) || stack.is(Items.ACTIVATOR_RAIL);
    }

    private void syncSlotToServer(Minecraft client, int slot) {
        if (slot < 0 || slot >= 9) return;
        SlotSwapper.swapWithHotbar(slot);
        if (client.getConnection() != null) {
            client.getConnection().send(new ServerboundSetCarriedItemPacket(slot));
        }
    }

    private void checkBowReleaseTrigger(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return;
        if (!AttributeSwapConfig.INSTANCE.enabled4 || !client.mouseHandler.isMouseGrabbed()) {
            wasHoldingBowUse = false;
            bowHoldTicks = 0;
            return;
        }
        boolean holdingBow = player.getMainHandItem().is(Items.BOW);
        boolean useDown = client.options.keyUse.isDown();
        if (holdingBow && useDown) {
            wasHoldingBowUse = true;
            bowHoldTicks++;
        } else {
            if (wasHoldingBowUse && bowHoldTicks >= 3 && tntCartStage == 0) {
                if (client.hitResult instanceof BlockHitResult blockHit && client.hitResult.getType() == HitResult.Type.BLOCK) {
                    executeInstaCart(client, blockHit, true);
                }
            }
            wasHoldingBowUse = false;
            bowHoldTicks = 0;
        }
    }

    private void executeInstaCart(Minecraft client, BlockHitResult blockHit, boolean fromBow) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null) return;

        int railSlot = findRailSlot(player);
        int cartSlot = findTntMinecartSlot(player);
        if (railSlot < 0 || cartSlot < 0) return;

        tntOriginalSlot = player.getInventory().getSelectedSlot();

        syncSlotToServer(client, railSlot);
        client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, blockHit);

        BlockPos railPos = blockHit.getBlockPos().relative(blockHit.getDirection());
        BlockHitResult railCenterHit = new BlockHitResult(
                Vec3.atCenterOf(railPos),
                Direction.UP,
                railPos,
                false
        );
        syncSlotToServer(client, cartSlot);
        client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, railCenterHit);

        if (fromBow) {
            tntCartStage = 1;
            tntStageTimer = 2;
        } else {
            tntCartStage = 2;
            tntStageTimer = 1;
        }
    }

    private void tickNaturalReturn(Minecraft client) {
        if (tntCartStage == 0) return;
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null) {
            resetTntCartState();
            return;
        }

        if (tntStageTimer > 0) {
            tntStageTimer--;
            return;
        }

        if (tntCartStage == 1) {
            syncSlotToServer(client, tntOriginalSlot);
            resetTntCartState();
        } else if (tntCartStage == 2) {
            int igniterSlot = findIgniterSlot(player);
            if (igniterSlot >= 0 && client.hitResult instanceof BlockHitResult blockHit && client.hitResult.getType() == HitResult.Type.BLOCK) {
                syncSlotToServer(client, igniterSlot);
                client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, blockHit);
            }
            syncSlotToServer(client, tntOriginalSlot);
            resetTntCartState();
        }
    }

    private void resetTntCartState() {
        tntCartStage = 0;
        tntStageTimer = 0;
        tntOriginalSlot = -1;
    }

    private int findRailSlot(Player player) {
        int configured = AttributeSwapConfig.INSTANCE.railSlot4;
        if (configured >= 1 && configured <= 9 && isRailItem(player.getInventory().getItem(configured - 1))) {
            return configured - 1;
        }
        for (int i = 0; i < 9; i++) {
            if (isRailItem(player.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    private int findTntMinecartSlot(Player player) {
        int configured = AttributeSwapConfig.INSTANCE.tntCartSlot4;
        if (configured >= 1 && configured <= 9 && player.getInventory().getItem(configured - 1).is(Items.TNT_MINECART)) {
            return configured - 1;
        }
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(Items.TNT_MINECART)) return i;
        }
        return -1;
    }

    private int findIgniterSlot(Player player) {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE)) return i;
        }
        return -1;
    }

    private void handlePearlDoubleRightClick(Minecraft client) {
        Player player = client.player;
        if (player == null) return;
        boolean holdingPearl = player.getMainHandItem().is(Items.ENDER_PEARL);
        if (pearlDoubleClickTimer > 0) {
            pearlDoubleClickTimer = 0;
            int windChargeSlot = findWindChargeSlot(player);
            if (windChargeSlot >= 0) {
                syncSlotToServer(client, windChargeSlot);
                pendingWindChargeUse = true;
            }
        } else if (holdingPearl) {
            pearlDoubleClickTimer = DOUBLE_CLICK_WINDOW_TICKS;
        }
    }

    private void tryStartCombo(Minecraft client) {
        if (supplyMode != 0) return; // 应急吃食物/丢经验瓶期间不触发自动切武器
        Player player = client.player;
        if (player == null) return;
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        int slotA = -1, slotB = -1;
        if (cfg.enabled1) { slotA = cfg.primarySlot1 - 1; slotB = cfg.secondarySlot1 - 1; }
        else if (cfg.enabled2) { slotA = cfg.primarySlot2 - 1; slotB = cfg.secondarySlot2 - 1; }
        else if (cfg.enabled3) { slotA = cfg.primarySlot3 - 1; slotB = cfg.secondarySlot3 - 1; }
        if (slotA < 0 || slotA >= 9) return;

        int currentSlot = player.getInventory().getSelectedSlot();
        ItemStack currentItem = player.getMainHandItem();
        ItemStack stackA = player.getInventory().getItem(slotA);
        ItemStack stackB = (slotB >= 0 && slotB < 9) ? player.getInventory().getItem(slotB) : ItemStack.EMPTY;

        if (currentItem.is(Items.MACE)) {
            if (stackB.is(Items.WIND_CHARGE) && currentSlot != slotB) { syncSlotToServer(client, slotB); return; }
            if (stackA.is(Items.WIND_CHARGE) && currentSlot != slotA) { syncSlotToServer(client, slotA); return; }
            if (isSpearItem(stackA) && currentSlot != slotA) {
                if (player.onGround()) {
                    int windChargeSlot = findWindChargeSlot(player);
                    syncSlotToServer(client, windChargeSlot >= 0 ? windChargeSlot : slotA);
                    return;
                }
            } else {
                return;
            }
        }

        if (isSpearItem(stackA) || isSpearItem(stackB)) {
            int spearSlot = isSpearItem(stackA) ? slotA : slotB;
            int followUpSlot = (spearSlot == slotA) ? slotB : slotA;
            syncSlotToServer(client, spearSlot);
            if (followUpSlot >= 0 && followUpSlot < 9 && followUpSlot != spearSlot) {
                attackSlot = spearSlot;
                returnSlot = followUpSlot;
                stageTimer = Math.max(1, cfg.attackDelayTicks);
                comboStage = 3;
            }
            return;
        }

        int targetMaceSlot = slotA;
        int targetReturnSlot = (slotB >= 0 && slotB < 9) ? slotB : currentSlot;
        if (stackB.is(Items.MACE)) { targetMaceSlot = slotB; targetReturnSlot = slotA; }
        else if (stackA.is(Items.MACE)) { targetMaceSlot = slotA; targetReturnSlot = (slotB >= 0 && slotB < 9) ? slotB : currentSlot; }

        while (client.options.keyAttack.consumeClick()) {}
        syncSlotToServer(client, targetMaceSlot);
        attackSlot = targetMaceSlot;
        returnSlot = targetReturnSlot;
        stageTimer = Math.max(1, cfg.attackDelayTicks);
        comboStage = 1;
    }

    private boolean isSpearItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id != null && id.getPath().contains("spear");
    }

    private int findWindChargeSlot(Player player) {
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(Items.WIND_CHARGE)) return i;
        }
        return -1;
    }

    private void performRealAttack(Minecraft client) {
        if (client.player == null || client.gameMode == null) return;
        HitResult hit = client.hitResult;
        if (hit != null && hit.getType() == HitResult.Type.ENTITY && hit instanceof EntityHitResult entityHit) {
            client.gameMode.attack(client.player, entityHit.getEntity());
        }
        client.player.resetAttackStrengthTicker();
    }

    private void resetCombo() {
        comboStage = 0; stageTimer = 0; attackSlot = -1; returnSlot = -1;
    }

    private void onPresetToggled(Minecraft client, String presetName, boolean enabled, boolean exclusiveGroup, boolean autoEquipped) {
        if (exclusiveGroup) resetCombo();
        AttributeSwapConfig.save();
        sendEnabledState();
        if (client.player != null) {
            String displayName = (presetName == null || presetName.isBlank()) ? "未命名预设" : presetName;
            String suffix = exclusiveGroup ? "（已自动关闭其他模式）" : "";
            String equipTip = autoEquipped ? " §e[已自动从背包配装]" : "";
            client.player.sendOverlayMessage(
                    Component.literal("§6[" + displayName + "] §f" + (enabled ? "§a已开启" + suffix + equipTip : "§c已关闭"))
            );
        }
    }

    public static void syncKeyMappingsFromConfig() {
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        if (toggleKey1 != null) toggleKey1.setKey(InputConstants.Type.KEYBOARD.getOrCreate(cfg.key1));
        if (toggleKey2 != null) toggleKey2.setKey(InputConstants.Type.KEYBOARD.getOrCreate(cfg.key2));
        if (toggleKey3 != null) toggleKey3.setKey(InputConstants.Type.KEYBOARD.getOrCreate(cfg.key3));
        if (toggleKey4 != null) toggleKey4.setKey(InputConstants.Type.KEYBOARD.getOrCreate(cfg.key4));
        if (emergencySupplyKey != null) emergencySupplyKey.setKey(InputConstants.Type.KEYBOARD.getOrCreate(cfg.emergencyKey));
        KeyMapping.resetMapping();
    }

    public static void sendEnabledState() {
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean anyEnabled = cfg.enabled1 || cfg.enabled2 || cfg.enabled3 || cfg.enabled4;
        if (ClientPlayNetworking.canSend(AttributeSwapEnabledPayload.TYPE)) {
            ClientPlayNetworking.send(new AttributeSwapEnabledPayload(anyEnabled));
        }
    }
}
