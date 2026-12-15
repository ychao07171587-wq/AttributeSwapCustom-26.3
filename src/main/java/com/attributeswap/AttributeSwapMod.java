package com.attributeswap;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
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
import org.lwjgl.glfw.GLFW;

public class AttributeSwapMod implements ClientModInitializer {
    private static KeyMapping toggleKey1;
    private static KeyMapping toggleKey2;
    private static KeyMapping toggleKey3;

    // Auto TNT Minecart 独立触发按键（默认 V 键）
    private static KeyMapping autoTntCartKey;
    // 新增：火焰弓射箭自动放铁轨+TNT矿车开关（默认 B 键）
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
    // 0 = 空闲
    // 1 = 放置 TNT 矿车（手动 V 键模式，下一步还会自动点火）
    // 2 = 点火并切回原武器（手动 V 键模式）
    // 3 = 放置 TNT 矿车（火焰弓模式，矿车直接被飞来的火焰箭引爆，无需点火器，放完直接切回原武器）
    private static int tntCartStage = 0;
    private static int tntOriginalSlot = -1;

    // 追踪拉弓状态（用于检测“松开右键射箭瞬间”）
    private static boolean wasDrawingBow = false;
    private static int bowDrawTicks = 0;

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
                GLFW.GLFW_KEY_V,
                category
        ));

        // 注册火焰弓自动矿车开关热键（默认 B 键）
        bowAutoTntToggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.bowtnttoggle",
                InputConstants.Type.KEYBOARD,
                GLFW.GLFW_KEY_B,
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

            // 切换“火焰弓射箭自动瞬爆矿车”开关
            while (bowAutoTntToggleKey.consumeClick()) {
                bowAutoTntEnabled = !bowAutoTntEnabled;
                if (client.player != null) {
                    client.player.sendOverlayMessage(
                            Component.literal("§6[火焰弓瞬爆矿车] §f" + (bowAutoTntEnabled ? "§a已开启" : "§c已关闭"))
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
                wasDrawingBow = false;
                bowDrawTicks = 0;
                return;
            }

            // 检测火焰弓拉弓 -> 松开射箭瞬间自动接铁轨 + TNT 矿车
            checkBowReleaseTrigger(client);

            // 处理 Auto TNT Minecart 的后续阶段（完全独立，不干扰任何 Mode）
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

    /**
     * 监测玩家使用弓（Bow）拉弓并松开射箭的瞬间：
     * 松开右键的同一 Tick，原版已经把火焰箭发射出去了，此时立刻接管放铁轨 + 放 TNT 矿车！
     */
    private void checkBowReleaseTrigger(Minecraft client) {
        Player player = client.player;
        if (player == null) return;

        if (!bowAutoTntEnabled) {
            wasDrawingBow = false;
            bowDrawTicks = 0;
            return;
        }

        boolean isUsingBow = player.isUsingItem() && player.getUseItem().is(Items.BOW);
        if (isUsingBow) {
            wasDrawingBow = true;
            bowDrawTicks++;
        } else {
            // 上一 Tick 还在拉弓，这一 Tick 停止使用（且拉弓超过 3 Tick 确认已射出箭）
            if (wasDrawingBow && bowDrawTicks >= 3 && tntCartStage == 0) {
                startAutoTntMinecart(client, true);
            }
            wasDrawingBow = false;
            bowDrawTicks = 0;
        }
    }

    /**
     * @param fromBow true = 由火焰弓射箭触发（放完铁轨和矿车直接切回弓，矿车会被火焰箭直接引爆）；
     *                false = 由 V 键手动触发（放完铁轨和矿车后还会自动用打火石/火焰弹点火）。
     */
    private void startAutoTntMinecart(Minecraft client, boolean fromBow) {
        Player player = client.player;
        if (player == null || client.gameMode == null) return;

        if (!(client.hitResult instanceof BlockHitResult blockHit) || client.hitResult.getType() != HitResult.Type.BLOCK) {
            return;
        }

        int railSlot = findRailSlot(player);
        int tntCartSlot = findTntMinecartSlot(player);
        if (railSlot < 0 || tntCartSlot < 0) {
            if (!fromBow) {
                player.sendOverlayMessage(Component.literal("§c[Auto TNT Cart] 快捷栏缺少铁轨或 TNT 矿车！"));
            }
            return;
        }

        tntOriginalSlot = player.getInventory().getSelectedSlot();

        // 第 0 步：切到铁轨并立即放置
        SlotSwapper.swapWithHotbar(railSlot);
        client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, blockHit);
        player.swing(InteractionHand.MAIN_HAND);

        // 火焰弓触发进入阶段 3（放完矿车就完成），手动触发进入阶段 1（放完矿车继续点火）
        tntCartStage = fromBow ? 3 : 1;
    }

    private void tickAutoTntMinecart(Minecraft client) {
        if (tntCartStage == 0) return;

        Player player = client.player;
        if (player == null || client.gameMode == null) {
            tntCartStage = 0;
            tntOriginalSlot = -1;
            return;
        }

        if (tntCartStage == 1 || tntCartStage == 3) {
            boolean fromBow = (tntCartStage == 3);
            int tntCartSlot = findTntMinecartSlot(player);
            if (tntCartSlot >= 0 && client.hitResult instanceof BlockHitResult blockHit && client.hitResult.getType() == HitResult.Type.BLOCK) {
                SlotSwapper.swapWithHotbar(tntCartSlot);
                client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, blockHit);
                player.swing(InteractionHand.MAIN_HAND);

                if (fromBow) {
                    // 火焰箭已射出，矿车放下即瞬爆，直接切回原来的弓/武器结束！
                    if (tntOriginalSlot >= 0 && tntOriginalSlot < 9) {
                        SlotSwapper.swapWithHotbar(tntOriginalSlot);
                    }
                    tntCartStage = 0;
                    tntOriginalSlot = -1;
                } else {
                    tntCartStage = 2;
                }
            } else {
                if (tntOriginalSlot >= 0 && tntOriginalSlot < 9) {
                    SlotSwapper.swapWithHotbar(tntOriginalSlot);
                }
                tntCartStage = 0;
                tntOriginalSlot = -1;
            }
        } else if (tntCartStage == 2) {
            int igniterSlot = findIgniterSlot(player);
            if (igniterSlot >= 0 && client.hitResult instanceof BlockHitResult blockHit && client.hitResult.getType() == HitResult.Type.BLOCK) {
                SlotSwapper.swapWithHotbar(igniterSlot);
                client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, blockHit);
                player.swing(InteractionHand.MAIN_HAND);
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

        if (currentItem.is(Items.MACE)) {
            if (stackB.is(Items.WIND_CHARGE) && currentSlot != slotB) {
                SlotSwapper.swapWithHotbar(slotB);
                return;
            }
            if (stackA.is(Items.WIND_CHARGE) && currentSlot != slotA) {
                SlotSwapper.swapWithHotbar(slotA);
                return;
            }
            if (isSpearItem(stackA) && currentSlot != slotA) {
                int windChargeSlot = findWindChargeSlot(player);
                if (windChargeSlot >= 0) {
                    SlotSwapper.swapWithHotbar(windChargeSlot);
                } else {
                    SlotSwapper.swapWithHotbar(slotA);
                }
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

        if (stackB.is(Items.MACE)) {
            targetMaceSlot = slotB;
            targetReturnSlot = slotA;
        } else if (stackA.is(Items.MACE)) {
            targetMaceSlot = slotA;
            targetReturnSlot = (slotB >= 0 && slotB < 9) ? slotB : currentSlot;
        }

        while (client.options.keyAttack.consumeClick()) {
        }

        SlotSwapper.swapWithHotbar(targetMaceSlot);

        int delay = Math.max(1, cfg.attackDelayTicks);
        attackSlot = targetMaceSlot;
        returnSlot = targetReturnSlot;
        stageTimer = delay;
        comboStage = 1;
    }

    private boolean isSpearItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id != null && id.getPath().contains("spear");
    }

    private int findWindChargeSlot(Player player) {
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(Items.WIND_CHARGE)) {
                return i;
            }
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
        comboStage = 0;
        stageTimer = 0;
        attackSlot = -1;
        returnSlot = -1;
    }

    private void onPresetToggled(Minecraft client, String presetName, boolean enabled) {
        resetCombo();
        AttributeSwapConfig.save();
        sendEnabledState();
        if (client.player != null) {
            String displayName = (presetName == null || presetName.isBlank()) ? "未命名预设" : presetName;
            client.player.sendOverlayMessage(
                    Component.literal("§6[" + displayName + "] §f" + (enabled ? "§a已开启（已自动关闭其他模式）" : "§c已关闭"))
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
