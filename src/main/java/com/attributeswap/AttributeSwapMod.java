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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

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

    // 拟人化分段状态机：
    // 0 = 空闲
    // 1 = 已切到铁轨，等待1Tick放铁轨并切矿车
    // 2 = 已放铁轨并切到矿车，等待1Tick放矿车
    // 3 = 已放矿车，停留2Tick后自然切回原武器
    // 10 = 手动V键点火阶段
    private static int tntCartStage = 0;
    private static int tntStageTimer = 0;
    private static int tntOriginalSlot = -1;
    private static int savedRailSlot = -1;
    private static int savedCartSlot = -1;
    private static BlockHitResult savedBlockHit = null;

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
                onPresetToggled(client, cfg.name1, cfg.enabled1, true);
            }
            while (toggleKey2.consumeClick()) {
                boolean nextState = !cfg.enabled2;
                cfg.enabled2 = nextState;
                if (nextState) { cfg.enabled1 = false; cfg.enabled3 = false; }
                onPresetToggled(client, cfg.name2, cfg.enabled2, true);
            }
            while (toggleKey3.consumeClick()) {
                boolean nextState = !cfg.enabled3;
                cfg.enabled3 = nextState;
                if (nextState) { cfg.enabled1 = false; cfg.enabled2 = false; }
                onPresetToggled(client, cfg.name3, cfg.enabled3, true);
            }
            while (toggleKey4.consumeClick()) {
                cfg.enabled4 = !cfg.enabled4;
                onPresetToggled(client, cfg.name4, cfg.enabled4, false);
            }

            while (autoTntCartKey.consumeClick()) {
                if (client.player != null && client.mouseHandler.isMouseGrabbed() && tntCartStage == 0) {
                    if (client.hitResult instanceof BlockHitResult blockHit && client.hitResult.getType() == HitResult.Type.BLOCK) {
                        beginNaturalInstaCart(client, blockHit, false);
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
            tickNaturalInstaCart(client);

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
                    if (attackSlot >= 0) SlotSwapper.swapWithHotbar(attackSlot);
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
                        SlotSwapper.swapWithHotbar(returnSlot);
                        if (client.player.getInventory().getItem(returnSlot).is(Items.MACE)) {
                            performRealAttack(client);
                        }
                    }
                    resetCombo();
                }
            } else if (comboStage == 2) {
                if (stageTimer > 0) stageTimer--;
                if (stageTimer <= 0) {
                    if (returnSlot >= 0) SlotSwapper.swapWithHotbar(returnSlot);
                    resetCombo();
                }
            }
        });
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
            // 玩家自己松开右键射箭后，只要蓄力 >= 3 Tick 且准星在 4.5 格方块范围内，立即启动自然分段放置
            if (wasHoldingBowUse && bowHoldTicks >= 3 && tntCartStage == 0) {
                if (client.hitResult instanceof BlockHitResult blockHit && client.hitResult.getType() == HitResult.Type.BLOCK) {
                    beginNaturalInstaCart(client, blockHit, true);
                }
            }
            wasHoldingBowUse = false;
            bowHoldTicks = 0;
        }
    }

    private void beginNaturalInstaCart(Minecraft client, BlockHitResult blockHit, boolean fromBow) {
        LocalPlayer player = client.player;
        if (player == null) return;

        int railSlot = findRailSlot(player);
        int cartSlot = findTntMinecartSlot(player);
        if (railSlot < 0 || cartSlot < 0) return;

        tntOriginalSlot = player.getInventory().getSelectedSlot();
        savedRailSlot = railSlot;
        savedCartSlot = cartSlot;
        savedBlockHit = blockHit;

        // 第 1 步（当前 Tick）：像真人按键一样先把快捷栏切到铁轨（第一人称手臂会真实抬起铁轨）
        syncSlotToServer(client, savedRailSlot);
        tntCartStage = fromBow ? 1 : 10;
        tntStageTimer = 1;
    }

    private void tickNaturalInstaCart(Minecraft client) {
        if (tntCartStage == 0) return;
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null || savedBlockHit == null) {
            resetTntCartState();
            return;
        }

        if (tntStageTimer > 0) {
            tntStageTimer--;
            return;
        }

        if (tntCartStage == 1) {
            // 第 2 步（50ms 后）：放下铁轨，同时把快捷栏切到 TNT 矿车（画面里能看到手里切出了矿车）
            client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, savedBlockHit);
            syncSlotToServer(client, savedCartSlot);
            tntCartStage = 2;
            tntStageTimer = 1;
        } else if (tntCartStage == 2) {
            // 第 3 步（再过 50ms）：在铁轨正中心放下 TNT 矿车，迎击正在飞来的火焰箭
            BlockPos railPos = savedBlockHit.getBlockPos().relative(savedBlockHit.getDirection());
            BlockHitResult railCenterHit = new BlockHitResult(
                    Vec3.atCenterOf(railPos),
                    Direction.UP,
                    railPos,
                    false
            );
            client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, railCenterHit);
            tntCartStage = 3;
            tntStageTimer = 2; // 停留 2 Tick（100ms）模拟真人松手缓冲
        } else if (tntCartStage == 3) {
            // 第 4 步：自然切回原来的弓/武器，全程无任何字幕提示
            syncSlotToServer(client, tntOriginalSlot);
            resetTntCartState();
        } else if (tntCartStage == 10) {
            // 手动 V 键分支：放铁轨 + 切矿车
            client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, savedBlockHit);
            syncSlotToServer(client, savedCartSlot);
            tntCartStage = 11;
            tntStageTimer = 1;
        } else if (tntCartStage == 11) {
            // 手动 V 键分支：放矿车 + 切打火石
            BlockPos railPos = savedBlockHit.getBlockPos().relative(savedBlockHit.getDirection());
            BlockHitResult railCenterHit = new BlockHitResult(
                    Vec3.atCenterOf(railPos),
                    Direction.UP,
                    railPos,
                    false
            );
            client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, railCenterHit);
            int igniterSlot = findIgniterSlot(player);
            if (igniterSlot >= 0) {
                syncSlotToServer(client, igniterSlot);
                tntCartStage = 12;
                tntStageTimer = 1;
            } else {
                tntCartStage = 3;
                tntStageTimer = 2;
            }
        } else if (tntCartStage == 12) {
            BlockPos railPos = savedBlockHit.getBlockPos().relative(savedBlockHit.getDirection());
            BlockHitResult railCenterHit = new BlockHitResult(
                    Vec3.atCenterOf(railPos),
                    Direction.UP,
                    railPos,
                    false
            );
            client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, railCenterHit);
            tntCartStage = 3;
            tntStageTimer = 2;
        }
    }

    private void resetTntCartState() {
        tntCartStage = 0;
        tntStageTimer = 0;
        tntOriginalSlot = -1;
        savedRailSlot = -1;
        savedCartSlot = -1;
        savedBlockHit = null;
    }

    private int findRailSlot(Player player) {
        int configured = AttributeSwapConfig.INSTANCE.railSlot4;
        if (configured >= 1 && configured <= 9) return configured - 1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(Items.RAIL) || stack.is(Items.POWERED_RAIL)
                    || stack.is(Items.DETECTOR_RAIL) || stack.is(Items.ACTIVATOR_RAIL)) return i;
        }
        return -1;
    }

    private int findTntMinecartSlot(Player player) {
        int configured = AttributeSwapConfig.INSTANCE.tntCartSlot4;
        if (configured >= 1 && configured <= 9) return configured - 1;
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
                SlotSwapper.swapWithHotbar(windChargeSlot);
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
            if (stackB.is(Items.WIND_CHARGE) && currentSlot != slotB) { SlotSwapper.swapWithHotbar(slotB); return; }
            if (stackA.is(Items.WIND_CHARGE) && currentSlot != slotA) { SlotSwapper.swapWithHotbar(slotA); return; }
            if (isSpearItem(stackA) && currentSlot != slotA) {
                int windChargeSlot = findWindChargeSlot(player);
                SlotSwapper.swapWithHotbar(windChargeSlot >= 0 ? windChargeSlot : slotA);
                return;
            }
            return;
        }

        if (isSpearItem(stackA) || isSpearItem(stackB)) {
            int spearSlot = isSpearItem(stackA) ? slotA : slotB;
            int followUpSlot = (spearSlot == slotA) ? slotB : slotA;
            SlotSwapper.swapWithHotbar(spearSlot);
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
        SlotSwapper.swapWithHotbar(targetMaceSlot);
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

    private void onPresetToggled(Minecraft client, String presetName, boolean enabled, boolean exclusiveGroup) {
        if (exclusiveGroup) resetCombo();
        AttributeSwapConfig.save();
        sendEnabledState();
        if (client.player != null) {
            String displayName = (presetName == null || presetName.isBlank()) ? "未命名预设" : presetName;
            String suffix = exclusiveGroup ? "（已自动关闭其他模式）" : "";
            client.player.sendOverlayMessage(
                    Component.literal("§6[" + displayName + "] §f" + (enabled ? "§a已开启" + suffix : "§c已关闭"))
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
