package com.attributeswap;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

public class AttributeSwapMod implements ClientModInitializer {
    private static KeyMapping toggleKey1;
    private static KeyMapping toggleKey2;
    private static KeyMapping toggleKey3;

    // 连招状态机：
    // 0 = 空闲
    // 1 = 重锤模式：已切到重锤，等待缓冲后砸下
    // 2 = 已完成攻击，等待停留缓冲后切到副栏位（如胸甲或风弹）
    // 3 = 长矛模式：已触发长矛突进（Dash），等待突进命中瞬间切重锤砸击
    private static int comboStage = 0;
    private static int stageTimer = 0;
    private static int attackSlot = -1;
    private static int returnSlot = -1;

    private static boolean wasAttackDown = false;

    @Override
    public void onInitializeClient() {
        AttributeSwapConfig.load();
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;

        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("attributeswap", "main")
        );

        toggleKey1 = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.toggle1",
                InputConstants.Type.KEYBOARD,
                cfg.key1,
                category
        ));

        toggleKey2 = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.toggle2",
                InputConstants.Type.KEYBOARD,
                cfg.key2,
                category
        ));

        toggleKey3 = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.toggle3",
                InputConstants.Type.KEYBOARD,
                cfg.key3,
                category
        ));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> sendEnabledState());

        // 1. 在原版处理左键攻击【之前】检测
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (client.player != null && client.mouseHandler.isMouseGrabbed()) {
                boolean attackDown = client.options.keyAttack.isDown();
                if (attackDown && !wasAttackDown && comboStage == 0) {
                    tryStartCombo(client);
                }
                wasAttackDown = attackDown;
            } else {
                wasAttackDown = false;
            }
        });

        // 2. 分阶段执行连招
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey1.consumeClick()) {
                cfg.enabled1 = !cfg.enabled1;
                onPresetToggled(client, cfg.name1, cfg.enabled1);
            }
            while (toggleKey2.consumeClick()) {
                cfg.enabled2 = !cfg.enabled2;
                onPresetToggled(client, cfg.name2, cfg.enabled2);
            }
            while (toggleKey3.consumeClick()) {
                cfg.enabled3 = !cfg.enabled3;
                onPresetToggled(client, cfg.name3, cfg.enabled3);
            }

            if (client.player == null) {
                resetCombo();
                return;
            }

            if (comboStage == 1) {
                // 模式 A（重锤模式）：缓冲延迟结束后，用重锤砸下去
                if (stageTimer > 0) {
                    stageTimer--;
                }
                if (stageTimer <= 0) {
                    if (attackSlot >= 0) {
                        SlotSwapper.swapWithHotbar(attackSlot);
                    }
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
                // 模式 B（长矛突进接重锤）：长矛突进飞出后，在接触敌人瞬间切到重锤并砸下！
                if (stageTimer > 0) {
                    stageTimer--;
                }
                if (stageTimer <= 0) {
                    if (returnSlot >= 0) {
                        SlotSwapper.swapWithHotbar(returnSlot);
                        // 如果切过去的是重锤，自动在突进终点补一记重锤砸击
                        if (client.player.getInventory().getItem(returnSlot).is(Items.MACE)) {
                            performRealAttack(client);
                        }
                    }
                    resetCombo();
                }
            } else if (comboStage == 2) {
                // 攻击后停留缓冲结束，切回原栏位（如第 3 格胸甲）
                if (stageTimer > 0) {
                    stageTimer--;
                }
                if (stageTimer <= 0) {
                    if (returnSlot >= 0) {
                        SlotSwapper.swapWithHotbar(returnSlot);
                    }
                    resetCombo();
                }
            }
        });
    }

    private void tryStartCombo(Minecraft client) {
        Player player = client.player;
        if (player == null) return;

        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        int slotA = -1;
        int slotB = -1;

        if (cfg.enabled1) {
            slotA = cfg.primarySlot1 - 1;
            slotB = cfg.secondarySlot1 - 1;
        } else if (cfg.enabled2) {
            slotA = cfg.primarySlot2 - 1;
            slotB = cfg.secondarySlot2 - 1;
        } else if (cfg.enabled3) {
            slotA = cfg.primarySlot3 - 1;
            slotB = cfg.secondarySlot3 - 1;
        }

        if (slotA < 0 || slotA >= 9) {
            return;
        }

        int currentSlot = player.getInventory().getSelectedSlot();
        ItemStack currentItem = player.getMainHandItem();
        ItemStack stackA = player.getInventory().getItem(slotA);
        ItemStack stackB = (slotB >= 0 && slotB < 9) ? player.getInventory().getItem(slotB) : ItemStack.EMPTY;

        // 1. 如果当前手里已经拿着重锤（Mace）：
        if (currentItem.is(Items.MACE)) {
            // 如果预设里有风弹（Wind Charge）或长矛（Spear），且你点左键想切回去继续连招：
            if (stackB.is(Items.WIND_CHARGE) && currentSlot != slotB) {
                SlotSwapper.swapWithHotbar(slotB);
                return;
            }
            if (stackA.is(Items.WIND_CHARGE) && currentSlot != slotA) {
                SlotSwapper.swapWithHotbar(slotA);
                return;
            }
            // 如果是长矛+重锤预设（Mode 1），砸完重锤再点左键，如果快捷栏有风弹则切风弹，否则切回长矛
            if (isSpearItem(stackA) && currentSlot != slotA) {
                // 优先找快捷栏里的风弹，方便你砸完直接风弹起飞；没有风弹则切回长矛
                int windChargeSlot = findWindChargeSlot(player);
                if (windChargeSlot >= 0) {
                    SlotSwapper.swapWithHotbar(windChargeSlot);
                } else {
                    SlotSwapper.swapWithHotbar(slotA);
                }
                return;
            }
            // 如果是 Elytra Mace 模式直接拿重锤砸人，0延迟放行！
            return;
        }

        // 2. 专门处理【长矛（Spear）模式】（如 Mode 1：Spear + Mace）
        if (isSpearItem(stackA) || isSpearItem(stackB)) {
            int spearSlot = isSpearItem(stackA) ? slotA : slotB;
            int followUpSlot = (spearSlot == slotA) ? slotB : slotA;

            // 立刻切到长矛，并且【绝对不吞掉左键点击】！
            // 让原版在这一 Tick 直接用长矛触发完整的 Lunge / Dash 突进！
            SlotSwapper.swapWithHotbar(spearSlot);

            if (followUpSlot >= 0 && followUpSlot < 9 && followUpSlot != spearSlot) {
                attackSlot = spearSlot;
                returnSlot = followUpSlot;
                // 等长矛突进飞出 2 Tick 后，自动切到重锤砸下去
                stageTimer = Math.max(1, cfg.attackDelayTicks);
                comboStage = 3;
            }
            return;
        }

        // 3. 专门处理【Elytra Mace 模式】（如 Mode 2：3号胸甲 + 8号重锤，已验证完美生效）
        int targetMaceSlot = slotA;
        int targetReturnSlot = (slotB >= 0 && slotB < 9) ? slotB : currentSlot;

        if (stackB.is(Items.MACE)) {
            targetMaceSlot = slotB;
            targetReturnSlot = slotA;
        } else if (stackA.is(Items.MACE)) {
            targetMaceSlot = slotA;
            targetReturnSlot = (slotB >= 0 && slotB < 9) ? slotB : currentSlot;
        }

        while (client.options.keyAttack.consumeClick()) {
            // 仅在重锤模式前清空胸甲/杂物的空挥
        }

        SlotSwapper.swapWithHotbar(targetMaceSlot);

        int delay = Math.max(1, cfg.attackDelayTicks);
        attackSlot = targetMaceSlot;
        returnSlot = targetReturnSlot;
        stageTimer = delay;
        comboStage = 1;
    }

    /**
     * 判断物品是否为长矛（兼容原版 26.3 新武器 Spear 或模组添加的长矛）
     */
    private boolean isSpearItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id != null && id.getPath().contains("spear");
    }

    /**
     * 在快捷栏（0-8）中寻找风弹（Wind Charge）
     */
    private int findWindChargeSlot(Player player) {
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(Items.WIND_CHARGE)) {
                return i;
            }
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
        comboStage = 0;
        stageTimer = 0;
        attackSlot = -1;
        returnSlot = -1;
    }

    private void onPresetToggled(Minecraft client, String presetName, boolean enabled) {
        AttributeSwapConfig.save();
        sendEnabledState();
        if (client.player != null) {
            String displayName = (presetName == null || presetName.isBlank()) ? "未命名预设" : presetName;
            client.player.sendOverlayMessage(
                    Component.literal("§6[" + displayName + "] §f" + (enabled ? "§a已开启" : "§c已关闭"))
            );
        }
    }

    public static void syncKeyMappingsFromConfig() {
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        if (toggleKey1 != null) {
            toggleKey1.setKey(InputConstants.Type.KEYBOARD.getOrCreate(cfg.key1));
        }
        if (toggleKey2 != null) {
            toggleKey2.setKey(InputConstants.Type.KEYBOARD.getOrCreate(cfg.key2));
        }
        if (toggleKey3 != null) {
            toggleKey3.setKey(InputConstants.Type.KEYBOARD.getOrCreate(cfg.key3));
        }
        KeyMapping.resetMapping();
    }

    public static void sendEnabledState() {
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean anyEnabled = cfg.enabled1 || cfg.enabled2 || cfg.enabled3;
        if (ClientPlayNetworking.canSend(AttributeSwapEnabledPayload.TYPE)) {
            ClientPlayNetworking.send(new AttributeSwapEnabledPayload(anyEnabled));
        }
    }
}
