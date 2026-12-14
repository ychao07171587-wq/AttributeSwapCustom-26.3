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
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

public class AttributeSwapMod implements ClientModInitializer {
    private static KeyMapping toggleKey1;
    private static KeyMapping toggleKey2;
    private static KeyMapping toggleKey3;

    // 连招状态机：0=空闲，1=已切到主武器等待缓冲挥击，2=已挥击等待停留后切副栏位
    private static int comboStage = 0;
    private static int stageTimer = 0;
    private static int pendingPrimarySlot = -1;
    private static int pendingSecondarySlot = -1;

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

        // 2. 分阶段执行“真人手速延迟切刀 -> 挥锤攻击 -> 停留缓冲 -> 切副栏位”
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
                // 阶段 1：等待缓冲时间结束，用目标武器（如 Mace）真正挥出左键攻击
                if (stageTimer > 0) {
                    stageTimer--;
                }
                if (stageTimer <= 0) {
                    // 确保当前确实拿在目标栏位上
                    if (pendingPrimarySlot >= 0) {
                        SlotSwapper.swapWithHotbar(pendingPrimarySlot);
                    }
                    performRealAttack(client);

                    // 进入阶段 2：攻击后在重锤上停留几个 Tick，让重锤暴击和鞘翅重锤模组完整生效
                    int holdTicks = Math.max(1, cfg.postAttackHoldTicks);
                    if (pendingSecondarySlot >= 0 && pendingSecondarySlot != pendingPrimarySlot) {
                        comboStage = 2;
                        stageTimer = holdTicks;
                    } else {
                        // 如果没有设置不同的副切栏位，直接停留在当前武器上结束连招
                        resetCombo();
                    }
                }
            } else if (comboStage == 2) {
                // 阶段 2：停留时间结束，平滑切到副切栏位
                if (stageTimer > 0) {
                    stageTimer--;
                }
                if (stageTimer <= 0) {
                    if (pendingSecondarySlot >= 0) {
                        SlotSwapper.swapWithHotbar(pendingSecondarySlot);
                    }
                    resetCombo();
                }
            }
        });
    }

    private void tryStartCombo(Minecraft client) {
        Player player = client.player;
        if (player == null) return;

        // 1. 如果当前手里已经拿着重锤（Mace），直接放行，0延迟正常左键砸人！
        if (player.getMainHandItem().is(Items.MACE)) {
            return;
        }

        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        int primarySlot = -1;
        int secondarySlot = -1;

        if (cfg.enabled1) {
            primarySlot = cfg.primarySlot1 - 1;
            secondarySlot = cfg.secondarySlot1 - 1;
        } else if (cfg.enabled2) {
            primarySlot = cfg.primarySlot2 - 1;
            secondarySlot = cfg.secondarySlot2 - 1;
        } else if (cfg.enabled3) {
            primarySlot = cfg.primarySlot3 - 1;
            secondarySlot = cfg.secondarySlot3 - 1;
        }

        if (primarySlot >= 0 && primarySlot < 9) {
            // 吞掉原本在非重锤物品上的这一次左键按下，防止用错误物品提前空挥
            while (client.options.keyAttack.consumeClick()) {
                // 清空本次原始点击队列
            }

            // 第 0 步：先切到目标武器栏位（例如重锤所在格）
            SlotSwapper.swapWithHotbar(primarySlot);

            // 设置缓冲延迟（默认 2 Tick），模拟人类按数字键后点左键的自然间隔
            int delay = Math.max(1, cfg.attackDelayTicks);
            pendingPrimarySlot = primarySlot;
            pendingSecondarySlot = (secondarySlot >= 0 && secondarySlot < 9) ? secondarySlot : -1;
            stageTimer = delay;
            comboStage = 1;
        }
    }

    /**
     * 模拟玩家真正用当前主手武器挥出一次左键攻击（兼容重锤暴击与第三方鞘翅重锤模组）
     */
    private void performRealAttack(Minecraft client) {
        if (client.player == null || client.gameMode == null) return;

        HitResult hit = client.hitResult;
        if (hit != null && hit.getType() == HitResult.Type.ENTITY && hit instanceof EntityHitResult entityHit) {
            client.gameMode.attack(client.player, entityHit.getEntity());
        }
        client.player.resetAttackStrengthTicker();
        if (client.getConnection() != null) {
            client.getConnection().send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
        }
    }

    private void resetCombo() {
        comboStage = 0;
        stageTimer = 0;
        pendingPrimarySlot = -1;
        pendingSecondarySlot = -1;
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
