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

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            syncKeyMappingsFromConfig();
            sendEnabledState();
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

            if (client.player == null) {
                resetCombo();
                resetTntCartState();
                pearlDoubleClickTimer = 0;
                pendingWindChargeUse = false;
                wasHoldingBowUse = false;
                bowHoldTicks = 0;
                wasFallFlying = false;
                pendingChestplateRestoreOnLand = false;
                return;
            }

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

    private boolean autoEquipForCombat
