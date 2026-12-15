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
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

public class AttributeSwapMod implements ClientModInitializer {
    private static KeyMapping toggleKey1;
    private static KeyMapping toggleKey2;
    private static KeyMapping toggleKey3;

    // Auto TNT Minecart 独立触发按键（默认 V 键）
    private static KeyMapping autoTntCartKey;
    // Mode 4：火焰弓射箭自动放铁轨+TNT矿车开关（默认小键盘 4 键）
    private static KeyMapping bowAutoTntToggleKey;
    private static boolean bowAutoTntEnabled = false;

    // 连招状态机（原有左键 Mode 1 / Mode 2 / Mode 3 逻辑，完全保持原样）：
    private static int comboStage = 0;
    private static int stageTimer = 0;
    private static int attackSlot = -1;
    private static int returnSlot = -1;

    private static boolean wasAttackDown = false;

    // 末影珍珠双击右键切风弹（Pearl Catching）状态变量（完全保持原样）
    private static boolean wasUseDown = false;
    private static int pearlDoubleClickTimer = 0;
    private static boolean pendingWindChargeUse = false;
    private static final int DOUBLE_CLICK_WINDOW_TICKS = 12;

    // Auto TNT Minecart 状态机：
    private static int tntCartStage = 0;
    private static int tntOriginalSlot = -1;

    // 追踪按住右键拉弓状态（直接基于 keyUse 状态，100% 精准捕捉松开瞬间）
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

        autoTntCartKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.autotntcart",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_V,
                category
        ));

        // Mode 4 开启快捷键已设为小键盘 4（Keypad 4）
        bowAutoTntToggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.bowtnttoggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_NUMPAD4,
                category
        ));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> sendEnabledState());

        // 1. 在原版处理按键【之前】检测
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

        // 2. 分阶段执行连招 & 互斥切换预设
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey1.consumeClick()) {
                boolean nextState = !cfg.enabled1;
                cfg.enabled1 = nextState;
                if (nextState) {
                    cfg.enabled2 = false;
                    cfg.enabled3 = false;
                }
                onPresetToggled(client, cfg.name1, cfg.enabled1);
            }
            while (toggleKey2.consumeClick()) {
                boolean nextState = !cfg.enabled2;
                cfg.enabled2 = nextState;
                if (nextState) {
                    cfg.enabled1 = false;
                    cfg.enabled3 = false;
                }
                onPresetToggled(client, cfg.name2, cfg.enabled2);
            }
            while (toggleKey3.consumeClick()) {
                boolean nextState = !cfg.enabled3;
                cfg.enabled3 = nextState;
                if (nextState) {
                    cfg.enabled1 = false;
                    cfg.enabled2 = false;
                }
                onPresetToggled(client, cfg.name3, cfg.enabled3);
            }

            // 切换 Mode 4“火焰弓射箭自动瞬爆矿车”开关（小键盘 4）
            while (bowAutoTntToggleKey.consumeClick()) {
                bowAutoTntEnabled = !bowAutoTntEnabled;
                if (client.player != null) {
                    client.player.sendOverlayMessage(
                            Component.literal("§6[Mode 4 · 火焰弓瞬爆矿车] §f" + (bowAutoTntEnabled ? "§a已开启" : "§c已关闭"))
                    );
                }
            }

            // 检测手动 V 键启动 Auto TNT Minecart
            while (autoTntCartKey.consumeClick()) {
                if (client.player != null && client.mouseHandler.isMouseGrabbed() && tntCartStage == 0) {
                    startAutoTntMinecart(client, false);
                }
            }

            if (client.player == null) {
                resetCombo();
                pearlDoubleClickTimer = 0;
                pendingWindChargeUse = false;
                tntCartStage = 0;
                tntOriginalSlot = -1;
                wasHoldingBowUse = false;
                bowHoldTicks = 0;
                return;
            }

            // 检测火焰弓拉弓 -> 松开射箭瞬间自动接铁轨 + TNT 矿车
            checkBowReleaseTrigger(client);

            // 处理手动 V 键 Auto TNT Minecart 的点火阶段
            tickAutoTntMinecart(client);

            if (pearlDoubleClickTimer > 0) {
                pearlDoubleClickTimer--;
            }

            if (pendingWindChargeUse) {
                pendingWindChargeUse = false;
                if (client.player.getMainHandItem().is(Items.WIND_CHARGE) && client.gameMode != null) {
                    client.gameMode.useItem(client.player, InteractionHand.MAIN_HAND);
                }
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
            } else if (comboStage == 3) {
                if (stageTimer > 0) {
                    stageTimer--;
                }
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

    // ==================== 火焰弓射箭自动瞬爆矿车 + 手动 Auto TNT Minecart ====================

    private void checkBowReleaseTrigger(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return;

        if (!bowAutoTntEnabled || !client.mouseHandler.isMouseGrabbed()) {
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
            // 刚才拿着弓按住右键（至少 3 Tick 保证原版射出了箭），现在松开了右键！
            if (wasHoldingBowUse && bowHoldTicks >= 3 && tntCartStage == 0) {
                startAutoTntMinecart(client, true);
            }
            wasHoldingBowUse = false;
            bowHoldTicks = 0;
        }
    }

    private void startAutoTntMinecart(Minecraft client, boolean fromBow) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null) return;

        // 必须准星指着 4.5 格内的方块才能放置铁轨和矿车
        if (!(client.hitResult instanceof BlockHitResult blockHit) || client.hitResult.getType() != HitResult.Type.BLOCK) {
            player.sendOverlayMessage(Component.literal("§c[Auto TNT Cart] 准星未指着方块或距离超过 4.5 格！"));
            return;
        }

        int railSlot = findRailSlot(player);
        int tntCartSlot = findTntMinecartSlot(player);
        if (railSlot < 0 || tntCartSlot < 0) {
            player.sendOverlayMessage(Component.literal("§c[Auto TNT Cart] 快捷栏缺少铁轨或 TNT 矿车！"));
            return;
        }

        tntOriginalSlot = player.getInventory().getSelectedSlot();

        // 1. 同一 Tick 切到铁轨并立即放置
        SlotSwapper.swapWithHotbar(railSlot);
        client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, blockHit);

        // 2. 同一 Tick 紧接着切到 TNT 矿车并放到刚放出的铁轨位置上（零延迟！）
        BlockHitResult railHit = new BlockHitResult(
                blockHit.getLocation().add(0, 0.125, 0),
                Direction.UP,
                blockHit.getBlockPos().relative(blockHit.getDirection()),
                false
        );
        SlotSwapper.swapWithHotbar(tntCartSlot);
        client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, railHit);

        if (fromBow) {
            // 火焰弓模式：放完铁轨和矿车立刻切回弓，矿车与火焰箭同时碰撞瞬爆！
            if (tntOriginalSlot >= 0 && tntOriginalSlot < 9) {
                SlotSwapper.swapWithHotbar(tntOriginalSlot);
            }
            tntCartStage = 0;
            tntOriginalSlot = -1;
        } else {
            // 手动 V 键模式：进入阶段 2，下一 Tick 自动用打火石/火焰弹点火
            tntCartStage = 2;
        }
    }

    private void tickAutoTntMinecart(Minecraft client) {
        if (tntCartStage == 0) return;

        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null) {
            tntCartStage = 0;
            tntOriginalSlot = -1;
            return;
        }

        if (tntCartStage == 2) {
            int igniterSlot = findIgniterSlot(player);
            if (igniterSlot >= 0 && client.hitResult instanceof BlockHitResult blockHit && client.hitResult.getType() == HitResult.Type.BLOCK) {
                SlotSwapper.swapWithHotbar(igniterSlot);
                client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, blockHit);
            }

            if (tntOriginalSlot >= 0 && tntOriginalSlot < 9) {
                SlotSwapper.swapWithHotbar(tntOriginalSlot);
            }
            tntCartStage = 0;
            tntOriginalSlot = -1;
        }
    }

    private int findRailSlot(Player player) {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(Items.RAIL)
                    || stack.is(Items.POWERED_RAIL)
                    || stack.is(Items.DETECTOR_RAIL)
                    || stack.is(Items.ACTIVATOR_RAIL)) {
                return i;
            }
        }
        return -1;
    }

    private int findTntMinecartSlot(Player player) {
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(Items.TNT_MINECART)) {
                return i;
            }
        }
        return -1;
    }

    private int findIgniterSlot(Player player) {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE)) {
                return i;
            }
        }
        return -1;
    }

    // ==================== 以下为原有全部代码（一字未改） ====================

    private void handlePearlDoubleRightClick(Minecraft client) {
        Player player = client.player;
        if (player == null) return;

        boolean holdingPearl = player.getMainHandItem().is(Items.ENDER_PEARL);

        if (pearlDoubleClickTimer > 0) {
            pearlDoubleClickTimer =
