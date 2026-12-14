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

    // 连招状态机：0=空闲，1=已切到目标武器等待缓冲挥击，2=已挥击等待停留后切副栏位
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

        // 2. 分阶段执行：切到目标武器 -> 真人缓冲延迟 -> 挥击 -> 停留缓冲 -> 切到副栏位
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
            } else if (comboStage == 2) {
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

        // 情况 1：你当前手里已经拿着重锤（Mace）
        if (currentItem.is(Items.MACE)) {
            // 如果当前预设包含风弹（Wind Charge）或其他副切栏位，且你就是想从重锤切过去：
            if (stackB.is(Items.WIND_CHARGE) && currentSlot != slotB) {
                SlotSwapper.swapWithHotbar(slotB);
                return;
            }
            if (stackA.is(Items.WIND_CHARGE) && currentSlot != slotA) {
                SlotSwapper.swapWithHotbar(slotA);
                return;
            }
            // 否则（比如在鞘翅重锤模式下直接拿重锤砸人），直接放行 0 延迟左键砸人！
            return;
        }

        // 情况 2：你手里拿着其他物品（比如胸甲、长矛、风弹），按预设执行自动切武器挥击
        int targetAttackSlot = slotA;
        int targetReturnSlot = (slotB >= 0 && slotB < 9) ? slotB : currentSlot;

        // 如果预设的两格里有一格是重锤，且当前不是长矛突进预设（即不包含风弹）：
        // 优先切到重锤砸下去，砸完切回另一格（比如第3格胸甲）
        if (!stackA.is(Items.WIND_CHARGE) && !stackB.is(Items.WIND_CHARGE)) {
            if (stackB.is(Items.MACE)) {
                targetAttackSlot = slotB;
                targetReturnSlot = slotA;
            } else if (stackA.is(Items.MACE)) {
                targetAttackSlot = slotA;
                targetReturnSlot = (slotB >= 0 && slotB < 9) ? slotB : currentSlot;
            }
        } else {
            // 如果是长矛/重锤 + 风弹预设：按主手栏位攻击 -> 停留缓冲 -> 切到副切栏位（风弹）
            targetAttackSlot = slotA;
            targetReturnSlot = (slotB >= 0 && slotB < 9) ? slotB : currentSlot;
        }

        // 如果切过去的武器本身就是长矛（Spear），保留原版左键以触发 Lunge 突进；
        // 如果是重锤（Mace），吞掉原始点击，等缓冲 1~2 Tick 拿稳后再砸下去
        if (!player.getInventory().getItem(targetAttackSlot).is(Items.WIND_CHARGE)) {
            while (client.options.keyAttack.consumeClick()) {
                // 清空原始点击
            }
        }

        SlotSwapper.swapWithHotbar(targetAttackSlot);

        int delay = Math.max(1, cfg.attackDelayTicks);
        attackSlot = targetAttackSlot;
        returnSlot = targetReturnSlot;
        stageTimer = delay;
        comboStage = 1;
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
