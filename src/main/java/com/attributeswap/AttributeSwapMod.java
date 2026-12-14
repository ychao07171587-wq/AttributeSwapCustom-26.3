package com.attributeswap;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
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
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.SwordItem;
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

        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.attributeswap.toggle",
                InputConstants.Type.KEYSYM,
                InputConstants.KEY_G,
                category
        ));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> syncStateToServer());

        AttackEntityCallback.EVENT.register(this::onAttackEntity);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey.consumeClick()) {
                AttributeSwapConfig config = AttributeSwapConfig.INSTANCE;
                boolean nextState = !config.isAnyEnabled();
                config.swordSwap = nextState;
                config.axeSwap = nextState;
                config.maceSwap = nextState;
                AttributeSwapConfig.save();
                syncStateToServer();

                if (client.player != null) {
                    client.player.displayClientMessage(
                            Component.literal("§6[AttributeSwap] §f" + (nextState ? "§a已开启" : "§c已关闭")),
                            true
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

        AttributeSwapConfig config = AttributeSwapConfig.INSTANCE;
        if (!config.isAnyEnabled()) {
            return InteractionResult.PASS;
        }

        Inventory inv = player.getInventory();
        int currentSlot = inv.getSelectedSlot();
        int bestSlot = findBestWeaponSlot(inv, config);

        if (bestSlot != -1 && bestSlot != currentSlot) {
            SlotSwapper.swapWithHotbar(bestSlot);
            if (config.swapBack) {
                pendingReturnSlot = bestSlot;
                returnDelayTicks = Math.max(1, config.swapBackDelayTicks);
            }
        }

        return InteractionResult.PASS;
    }

    private int findBestWeaponSlot(Inventory inv, AttributeSwapConfig config) {
        int maxSlot = config.hotbarOnly ? 9 : 36;
        for (int i = 0; i < maxSlot; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) continue;

            if (config.maceSwap && stack.getItem() instanceof MaceItem) return i;
            if (config.axeSwap && stack.getItem() instanceof AxeItem) return i;
            if (config.swordSwap && stack.getItem() instanceof SwordItem) return i;
        }
        return -1;
    }

    public static void syncStateToServer() {
        if (ClientPlayNetworking.canSend(AttributeSwapEnabledPayload.TYPE)) {
            ClientPlayNetworking.send(
                    new AttributeSwapEnabledPayload(AttributeSwapConfig.INSTANCE.isAnyEnabled())
            );
        }
    }
}
