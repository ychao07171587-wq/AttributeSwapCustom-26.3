package com.attributeswap;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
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

    // 连招状态机：0=空闲，1=已切到重锤等待缓冲挥击，2=已挥击等待停留后切回原栏位
    private static int comboStage = 0;
    private static int stageTimer = 0;
    private static int maceSlot = -1;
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

        // 2. 分阶段执行：切到重锤 -> 真人缓冲延迟 -> 重锤挥击 -> 停留缓冲 -> 自动切回原栏位（胸甲）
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
                // 阶段 1：等待缓冲时间结束，用重锤（Mace）真正砸下去
                if (stageTimer > 0) {
                    stageTimer--;
                }
                if (stageTimer <= 0) {
                    if (maceSlot >= 0) {
                        SlotSwapper.swapWithHotbar(maceSlot);
                    }
                    performRealAttack(client);

                    // 进入阶段 2：在重锤上停留几个 Tick 让重锤暴击判定结算，然后切回原本的格子（如 3 号胸甲）
                    int holdTicks = Math.max(1, cfg.postAttackHoldTicks);
                    if (returnSlot >= 0 && returnSlot != maceSlot) {
                        comboStage = 2;
                        stageTimer = holdTicks;
                    } else {
                        resetCombo();
                    }
                }
            } else if (comboStage == 2) {
                // 阶段 2：停留时间结束，自动切回原栏位（例如第 3 格胸甲）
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

        // 如果当前手里已经拿着重锤（Mace），直接放行，0延迟正常左键砸人！
        if (player.getMainHandItem().is(Items.MACE)) {
            return;
        }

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

        // 自动识别预设的两个栏位里，哪一格放着重锤（Mace）！
        // 这样不管你把重锤放在“主手栏位”还是“副切栏位（比如第8格）”，都能精准识别并切过去砸人！
        int targetMaceSlot = -1;
        int targetReturnSlot = player.getInventory().getSelectedSlot(); // 默认砸完切回你按左键前正在拿的格子（如第3格胸甲）

        ItemStack stackA = player.getInventory().getItem(slotA);
        ItemStack stackB = (slotB >= 0 && slotB < 9) ? player.getInventory().getItem(slotB) : ItemStack.EMPTY;

        if (stackB.is(Items.MACE)) {
            targetMaceSlot = slotB;
            targetReturnSlot = slotA;
        } else if (stackA.is(Items.MACE)) {
            targetMaceSlot = slotA;
            if (slotB >= 0 && slotB < 9 && slotB != slotA) {
                targetReturnSlot = slotB;
            }
        } else {
            // 如果两格都没放重锤，则按默认顺序先切 slotA 攻击，再切 slotB
            targetMaceSlot = slotA;
            if (slotB >= 0 && slotB < 9) {
                targetReturnSlot = slotB;
            }
        }

        // 吞掉原本在胸甲/其他物品上的这一次左键按下，防止提前空挥
        while (client.options.keyAttack.consumeClick()) {
            // 清空原始点击
        }

        // 第 0 步：立刻切到重锤所在栏位（第 8 格）
        SlotSwapper.swapWithHotbar(targetMaceSlot);

        // 设置缓冲延迟（默认 2 Tick），模拟真人切出重锤后砸下的自然间隔
        int delay = Math.max(1, cfg.attackDelayTicks);
        maceSlot = targetMaceSlot;
        returnSlot = targetReturnSlot;
        stageTimer = delay;
        comboStage = 1;
    }

    /**
     * 模拟玩家真正用当前主手武器（重锤）打出一次左键攻击
     */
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
        maceSlot = -1;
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
