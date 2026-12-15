package com.attributeswap;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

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
                onPresetToggled(client, cfg.name1, cfg.enabled1, true, equipped);
            }
            while (toggleKey2.consumeClick()) {
                boolean nextState = !cfg.enabled2;
                cfg.enabled2 = nextState;
                if (nextState) { cfg.enabled1 = false; cfg.enabled3 = false; }
                boolean equipped = nextState && autoEquipForCombatPreset(client, 2);
                onPresetToggled(client, cfg.name2, cfg.enabled2, true, equipped);
            }
            while (toggleKey3.consumeClick()) {
                boolean nextState = !cfg.enabled3;
                cfg.enabled3 = nextState;
                if (nextState) { cfg.enabled1 = false; cfg.enabled2 = false; }
                boolean equipped = nextState && autoEquipForCombatPreset(client, 3);
                onPresetToggled(client, cfg.name3, cfg.enabled3, true, equipped);
            }
            while (toggleKey4.consumeClick()) {
                cfg.enabled4 = !cfg.enabled4;
                boolean equipped = cfg.enabled4 && autoEquipForInstaCart(client);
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
                return;
            }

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

    /**
     * 严格按照你在配置里设定的快捷栏格位（slotA / slotB），
     * 直接从主背包调出该模式需要的装备并无条件与原格位物品互换。
     */
    private boolean autoEquipForCombatPreset(Minecraft client, int presetIndex) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null || client.screen != null) return false;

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

        boolean isElytraMode = lowerName.contains("elytra") || lowerName.contains("鞘翅") || lowerName.contains("护甲");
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

    /**
     * 开启 Mode 4（瞬爆矿车）时：
     * - 3号格（索引2）：强制从背包调出弓（直接顶替原本的鞘翅/护甲等）
     * - 6号格（索引5，或配置的 railSlot4）：强制从背包调出铁轨
     * - 7号格（索引6，或配置的 tntCartSlot4）：强制从背包调出 TNT 矿车
     */
    private boolean autoEquipForInstaCart(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null || client.screen != null) return false;

        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean swappedAny = false;

        // 3号格放弓（索引 2）
        int targetBowSlot = 2;
        if (forceSwapIntoHotbar(client, targetBowSlot, s -> s.is(Items.BOW))) {
            swappedAny = true;
        }

        // 6号格放铁轨（默认索引 5，若你在配置里改了 railSlot4 则跟随配置）
        int targetRailSlot = (cfg.railSlot4 >= 1 && cfg.railSlot4 <= 9) ? cfg.railSlot4 - 1 : 5;
        if (forceSwapIntoHotbar(client, targetRailSlot, this::isRailItem)) {
            swappedAny = true;
        }

        // 7号格放 TNT 矿车（默认索引 6，若你在配置里改了 tntCartSlot4 则跟随配置）
        int targetCartSlot = (cfg.tntCartSlot4 >= 1 && cfg.tntCartSlot4 <= 9) ? cfg.tntCartSlot4 - 1 : 6;
        if (forceSwapIntoHotbar(client, targetCartSlot, s -> s.is(Items.TNT_MINECART))) {
            swappedAny = true;
        }

        return swappedAny;
    }

    /**
     * 无条件强制把主背包（9~35格）里的目标装备，与快捷栏指定格位（0~8格）的物品直接互换位置。
     */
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

        client.gameMode.handleInventoryMouseClick(syncId, backpackSlot, 0, ClickType.PICKUP, player);
        client.gameMode.handleInventoryMouseClick(syncId, hotbarContainerSlot, 0, ClickType.PICKUP, player);
        if (!player.inventoryMenu.getCarried().isEmpty()) {
            client.gameMode.handleInventoryMouseClick(syncId, backpackSlot, 0, ClickType.PICKUP, player);
        }
        return true;
    }

    private boolean isElytraOrChestplate(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.is(Items.ELYTRA)) return true;
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id != null && id.getPath().endsWith("_chestplate");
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
        int preferred = (configured >= 1 && configured <= 9) ? configured - 1 : 5;
        if (isRailItem(player.getInventory().getItem(preferred))) {
            return preferred;
        }
        for (int i = 0; i < 9; i++) {
            if (isRailItem(player.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    private int findTntMinecartSlot(Player player) {
        int configured = AttributeSwapConfig.INSTANCE.tntCartSlot4;
        int preferred = (configured >= 1 && configured <= 9) ? configured - 1 : 6;
        if (player.getInventory().getItem(preferred).is(Items.TNT_MINECART)) {
            return preferred;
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
