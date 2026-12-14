package com.attributeswap;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;

public class AttributeSwapMod implements ClientModInitializer {
    private static KeyMapping toggleKey1;
    private static KeyMapping toggleKey2;
    private static KeyMapping toggleKey3;

    private static int pendingReturnSlot = -1;
    private static int returnDelayTicks = 0;

    private static boolean wasAttackDown = false;
    private static boolean swappedThisSwing = false;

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
        AttackEntityCallback.EVENT.register(this::onAttackEntity);

// 1. 在 Tick 开始时（原版处理攻击按键之前）检测左键并瞬间切槽，确保属性零延迟生效
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
           if (client.player != null && client.mouseHandler.isMouseGrabbed()) {
                boolean attackDown = client.options.keyAttack.isDown();
                if (attackDown && !wasAttackDown && !swappedThisSwing) {
                    tryTriggerSwap(client.player);
                }
                if (!attackDown) {
                    swappedThisSwing = false;
                }
                wasAttackDown = attackDown;
            } else {
                wasAttackDown = false;
                swappedThisSwing = false;
            }
        });

        // 2. 在 Tick 结束时处理快捷键开关与 1 Tick 后的自动切回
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

            if (returnDelayTicks > 0) {
                returnDelayTicks--;
                if (returnDelayTicks == 0 && pendingReturnSlot != -1) {
                    SlotSwapper.swapWithHotbar(pendingReturnSlot);
                    pendingReturnSlot = -1;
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

    private InteractionResult onAttackEntity(
            Player player,
            Level level,
            InteractionHand hand,
            Entity target,
            @Nullable EntityHitResult hitResult
    ) {
        if (!level.isClientSide() || hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }

        if (!swappedThisSwing) {
            tryTriggerSwap(player);
        }

        return InteractionResult.PASS;
    }

    private void tryTriggerSwap(Player player) {
        // 防止在尚未切回原槽位时重复触发，避免覆盖 pendingReturnSlot 导致卡槽
        if (returnDelayTicks > 0 || pendingReturnSlot != -1) {
            return;
        }

        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        Inventory inv = player.getInventory();
        int currentSlot = inv.getSelectedSlot(); // 0-8

        int targetSlot = -1;
        if (cfg.enabled1 && currentSlot == cfg.primarySlot1 - 1) {
            targetSlot = cfg.secondarySlot1 - 1;
        } else if (cfg.enabled2 && currentSlot == cfg.primarySlot2 - 1) {
            targetSlot = cfg.secondarySlot2 - 1;
        } else if (cfg.enabled3 && currentSlot == cfg.primarySlot3 - 1) {
            targetSlot = cfg.secondarySlot3 - 1;
        }

        if (targetSlot >= 0 && targetSlot < 9 && targetSlot != currentSlot) {
            SlotSwapper.swapWithHotbar(targetSlot);
            pendingReturnSlot = currentSlot;
            returnDelayTicks = 1;
            swappedThisSwing = true;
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
