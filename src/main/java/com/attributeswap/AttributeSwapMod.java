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
    // 火焰弓射箭自动放铁轨+TNT矿车开关（默认 B 键）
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
                InputConstants.KEY_V,
                category
        ));

        bowAutoTntToggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.bowtnttoggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_B,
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
                    stage
