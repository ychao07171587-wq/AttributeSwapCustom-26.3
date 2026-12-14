package com.attributeswap;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.KeyMapping;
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
    private static KeyMapping toggleKey;
    private static int pendingReturnSlot = -1;
    private static int returnDelayTicks = 0;

    @Override
    public void onInitializeClient() {
        AttributeSwapConfig.load();

        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("attributeswap", "main")
        );

        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.toggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_G,
                category
        ));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> sendEnabledState());

        AttackEntityCallback.EVENT.register(this::onAttackEntity);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey.consumeClick()) {
                AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
                boolean nextState = !(cfg.enabled1 || cfg.enabled2 || cfg.enabled3);
                cfg.enabled1 = nextState;
                AttributeSwapConfig.save();
                sendEnabledState();

                if (client.player != null) {
                    client.player.sendOverlayMessage(
                            Component.literal("§6[AttributeSwap] §f" + (nextState ? "§a已开启" : "§c已关闭"))
                    );
                }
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
        }

        return InteractionResult.PASS;
    }

    public static void sendEnabledState() {
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean anyEnabled = cfg.enabled1 || cfg.enabled2 || cfg.enabled3;
        if (ClientPlayNetworking.canSend(AttributeSwapEnabledPayload.TYPE)) {
            ClientPlayNetworking.send(new AttributeSwapEnabledPayload(anyEnabled));
        }
    }
}
