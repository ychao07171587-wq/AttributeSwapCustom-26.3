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

public class AttributeSwapMod implements ClientModInitializer {
    private static KeyMapping toggleKey1;
    private static KeyMapping toggleKey2;
    private static KeyMapping toggleKey3;

    private static int pendingSecondarySlot = -1;
    private static int swapDelayTicks = 0;

    private static boolean wasAttackDown = false;
    private static boolean triggeredThisSwing = false;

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

        // 1. 在原版处理左键攻击【之前】：
        // 不管你当前手里拿的是哪一格，先瞬间切到【主手栏位】(例如 Slot 4 的 Spear)，
        // 让紧接着的原版左键攻击直接用 Spear 挥出去触发 Lunge 突进！
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (client.player != null && client.mouseHandler.isMouseGrabbed()) {
                boolean attackDown = client.options.keyAttack.isDown();
                if (attackDown && !wasAttackDown && !triggeredThisSwing) {
                    tryStartCombo(client.player);
                }
                if (!attackDown) {
                    triggeredThisSwing = false;
                }
                wasAttackDown = attackDown;
            } else {
                wasAttackDown = false;
                triggeredThisSwing = false;
            }
        });

        // 2. 在 1 Tick 后（Spear 已经挥完并触发 Lunge 冲锋后）：
        // 自动切到【副切栏位】(例如 Slot 9 的 Wind Charge) 并停留在上面！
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

            if (swapDelayTicks > 0) {
                swapDelayTicks--;
                if (swapDelayTicks == 0 && pendingSecondarySlot != -1) {
                    SlotSwapper.swapWithHotbar(pendingSecondarySlot);
                    pendingSecondarySlot = -1;
                }
            }
        });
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

    private void tryStartCombo(Player player) {
        if (swapDelayTicks > 0 || pendingSecondarySlot != -1) {
            return;
        }

        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        int primarySlot = -1;
        int secondarySlot = -1;

        // 按优先级读取当前开启的预设（不限制你当前手里拿的是哪一格，任何格子按左键都能触发！）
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

        if (primarySlot >= 0 && primarySlot < 9 && secondarySlot >= 0 && secondarySlot < 9) {
            // 第 1 步（0 Tick）：立刻切到主手栏位（4号 Spear），紧接着原版攻击就会挥出长矛触发突进
            if (player.getInventory().getSelectedSlot() != primarySlot) {
                SlotSwapper.swapWithHotbar(primarySlot);
            }
            // 第 2 步（1 Tick 后）：切到副切栏位（9号 Wind Charge）并停留在 Slot 9
            pendingSecondarySlot = secondarySlot;
            swapDelayTicks = 1;
            triggeredThisSwing = true;
        }
    }

    public static void sendEnabledState() {
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean anyEnabled = cfg.enabled1 || cfg.enabled2 || cfg.enabled3;
        if (ClientPlayNetworking.canSend(AttributeSwapEnabledPayload.TYPE)) {
            ClientPlayNetworking.send(new AttributeSwapEnabledPayload(anyEnabled));
        }
    }
}
