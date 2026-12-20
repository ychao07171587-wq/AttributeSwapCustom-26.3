package com.attributeswap;

import com.attributeswap.AttributeSwapConfig.LoadoutItem;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Predicate;

public class AttributeSwapMod implements ClientModInitializer {
    private static KeyMapping toggleKey1;
    private static KeyMapping toggleKey2;
    private static KeyMapping toggleKey3;
    private static KeyMapping toggleKey4;
    private static KeyMapping toggleKey5;
    private static KeyMapping loadoutSwitchKey;
    private static KeyMapping autoTntCartKey;
    private static KeyMapping emergencySupplyKey;

    private static int comboStage = 0;
    private static int stageTimer = 0;
    private static int attackSlot = -1;
    private static int returnSlot = -1;
    private static int finalRestoreSlot = -1;
    private static boolean wasAttackDown = false;

    private static boolean wasHoldingTridentUse = false;
    private static int tridentHoldTicks = 0;
    private static int riptideBoostWindowTicks = 0;

    private static boolean wasUseDown = false;
    private static int pearlDoubleClickTimer = 0;
    private static boolean pendingWindChargeUse = false;
    private static final int DOUBLE_CLICK_WINDOW_TICKS = 12;

    private static int tntCartStage = 0;
    private static int tntStageTimer = 0;
    private static int tntOriginalSlot = -1;
    private static BlockHitResult pendingTntBlockHit = null;
    private static boolean pendingTntFromBow = false;

    private static boolean wasHoldingBowUse = false;
    private static int bowHoldTicks = 0;

    private static boolean wasFallFlying = false;
    private static boolean pendingChestplateRestoreOnLand = false;

    private static int supplyMode = 0;
    private static int supplyOriginalHotbarSlot = -1;
    private static int supplyTargetHotbarSlot = -1;
    private static int supplySwappedBackpackSlot = -1;
    private static int alertCooldownTicks = 0;

    // 智能自动落地水 (Auto MLG) 状态
    private static int autoMlgStage = 0;
    private static int autoMlgTimer = 0;
    private static int autoMlgOriginalSlot = -1;
    private static int autoMlgToolSlot = -1;
    private static int autoMlgSwappedBackpackSlot = -1;
    private static BlockPos autoMlgPlacedPos = null;
    private static boolean autoMlgUsedBlockPlace = false;
    private static int spearDashSafeTicks = 0;
    private static int airIdleTicks = 0;
    private static float lastMlgYaw = 0.0f;
    private static float lastMlgPitch = 0.0f;
    private static int emergencyLookDownTicks = 0; // 紧急低头甩视角触发的落地水准备窗口

    private static LivingEntity hudTrackedTarget = null;
    private static float displayedHealthRatio = 1.0f;
    private static float damageTrailRatio = 1.0f;
    private static int hudHoldTicks = 0;

    private static Method cachedContainerClickMethod = null;
    private static Field cachedFireworkAttachedField = null;
    private static Field cachedFireworkLifeField = null;
    private static Field cachedFireworkLifetimeField = null;

    private static void sendOverlay(LocalPlayer player, Component message) {
        if (player != null && AttributeSwapConfig.INSTANCE.showOverlayMessages) {
            player.sendOverlayMessage(message);
        }
    }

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
        toggleKey5 = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.toggle5", InputConstants.Type.KEYBOARD, cfg.key5, category
        ));
        loadoutSwitchKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.loadoutswitch", InputConstants.Type.KEYBOARD, cfg.loadoutSwitchKey, category
        ));
        autoTntCartKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.autotntcart", InputConstants.Type.KEYBOARD, InputConstants.KEY_V, category
        ));
        emergencySupplyKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.attributeswap.emergencysupply", InputConstants.Type.KEYBOARD, cfg.emergencyKey, category
        ));

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("attributeswap", "target_health_hud"),
                AttributeSwapMod::renderTargetHealthBarHud
        );

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            syncKeyMappingsFromConfig();
            sendEnabledState();
            resetEmergencySupplyState();
            resetAutoMlgState();
            hudTrackedTarget = null;
            hudHoldTicks = 0;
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
                handleCombatModeToggle(client, 1);
            }
            while (toggleKey2.consumeClick()) {
                handleCombatModeToggle(client, 2);
            }
            while (toggleKey3.consumeClick()) {
                handleCombatModeToggle(client, 3);
            }
            while (toggleKey4.consumeClick()) {
                handleCombatModeToggle(client, 4);
            }
            while (toggleKey5.consumeClick()) {
                handleMode5Toggle(client);
            }
            while (loadoutSwitchKey.consumeClick()) {
                handleLoadoutSwitch(client);
            }

            while (autoTntCartKey.consumeClick()) {
                if (client.player != null && client.mouseHandler.isMouseGrabbed() && tntCartStage == 0) {
                    if (client.hitResult instanceof BlockHitResult blockHit && client.hitResult.getType() == HitResult.Type.BLOCK) {
                        executeInstaCart(client, blockHit, false);
                    }
                }
            }

            while (emergencySupplyKey.consumeClick()) {
                if (client.player != null && client.mouseHandler.isMouseGrabbed()) {
                    onEmergencySupplyKeyPressed(client);
                }
            }

            if (client.player == null) {
                resetCombo();
                resetTntCartState();
                resetEmergencySupplyState();
                resetAutoMlgState();
                pearlDoubleClickTimer = 0;
                pendingWindChargeUse = false;
                wasHoldingBowUse = false;
                bowHoldTicks = 0;
                wasHoldingTridentUse = false;
                tridentHoldTicks = 0;
                riptideBoostWindowTicks = 0;
                wasFallFlying = false;
                pendingChestplateRestoreOnLand = false;
                hudTrackedTarget = null;
                hudHoldTicks = 0;
                return;
            }

            updateHudTrackedTarget(client);
            tickEmergencyAlertAndSupply(client);
            tickAutoMlg(client);
            checkAutoChestplateOnGround(client);
            checkTridentReleaseState(client);
            checkBowReleaseTrigger(client);
            tickTntCartSequence(client);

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
                    int holdTicks = Math.max(1, cfg.postAttackHoldTicks);
                    if (finalRestoreSlot >= 0 && finalRestoreSlot != returnSlot) {
                        comboStage = 4;
                        stageTimer = holdTicks;
                    } else {
                        resetCombo();
                    }
                }
            } else if (comboStage == 4) {
                if (stageTimer > 0) stageTimer--;
                if (stageTimer <= 0) {
                    if (finalRestoreSlot >= 0) {
                        syncSlotToServer(client, finalRestoreSlot);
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

    // =========================================================================
    //  两套自定义 PvP 默认配装切换 + 智能 Breach / Density 重锤识别
    // =========================================================================

    private void handleLoadoutSwitch(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return;
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        cfg.activeLoadout = (cfg.activeLoadout == 1) ? 2 : 1;
        AttributeSwapConfig.save();

        boolean changed = syncHotbarToDefaultAndActiveModes(client);
        String name = (cfg.activeLoadout == 1) ? "配装 1 (前期/无鞘翅)" : "配装 2 (后期/有鞘翅)";
        String tip = changed ? " §e[已自动同步快捷栏]" : "";
        sendOverlay(player, Component.literal("§b[默认配装] §f已切换至 §a" + name + tip));
    }

    private Predicate<ItemStack> getMatcherForLoadoutItem(LoadoutItem item) {
        return switch (item) {
            case EMPTY -> null;
            case SWORD -> s -> !s.isEmpty() && isItemPathEndingWith(s, "_sword");
            case AXE -> s -> !s.isEmpty() && isItemPathEndingWith(s, "_axe");
            case PICKAXE -> s -> !s.isEmpty() && isItemPathEndingWith(s, "_pickaxe");
            case MACE -> s -> s.is(Items.MACE);
            case MACE_BREACH -> s -> s.is(Items.MACE) && getEnchantmentLevel(s, "breach") > 0;
            case MACE_DENSITY -> s -> s.is(Items.MACE) && getEnchantmentLevel(s, "density") > 0;
            case SPEAR -> this::isSpearItem;
            case TRIDENT -> s -> s.is(Items.TRIDENT);
            case BOW -> s -> s.is(Items.BOW);
            case SHIELD -> s -> s.is(Items.SHIELD);
            case COBWEB -> s -> s.is(Items.COBWEB);
            case WATER_BUCKET -> s -> s.is(Items.WATER_BUCKET);
            case ELYTRA -> s -> s.is(Items.ELYTRA);
            case FIREWORK -> s -> s.is(Items.FIREWORK_ROCKET);
            case WIND_CHARGE -> s -> s.is(Items.WIND_CHARGE);
            case ENDER_PEARL -> s -> s.is(Items.ENDER_PEARL);
            case GOLDEN_APPLE -> s -> s.is(Items.GOLDEN_APPLE);
            case ENCHANTED_GOLDEN_APPLE -> s -> s.is(Items.ENCHANTED_GOLDEN_APPLE);
            case GOLDEN_CARROT -> s -> s.is(Items.GOLDEN_CARROT);
            case RAIL -> this::isRailItem;
            case TNT_MINECART -> s -> s.is(Items.TNT_MINECART);
        };
    }

    private static boolean isItemPathEndingWith(ItemStack stack, String suffix) {
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id != null && id.getPath().endsWith(suffix);
    }

    private static int getEnchantmentLevel(ItemStack stack, String enchantKeyword) {
        if (stack.isEmpty()) return 0;
        ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
        if (enchantments == null || enchantments.isEmpty()) return 0;
        for (var entry : enchantments.entrySet()) {
            Holder<Enchantment> holder = entry.getKey();
            String keyName = holder.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
            if (keyName.contains(enchantKeyword)) {
                return entry.getIntValue();
            }
        }
        return 0;
    }

    private void handleCombatModeToggle(Minecraft client, int targetMode) {
        LocalPlayer player = client.player;
        if (player == null) return;

        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean wasActive = (targetMode == 1 && cfg.enabled1)
                || (targetMode == 2 && cfg.enabled2)
                || (targetMode == 3 && cfg.enabled3)
                || (targetMode == 4 && cfg.enabled4);
        boolean nextState = !wasActive;

        cfg.enabled1 = (targetMode == 1) && nextState;
        cfg.enabled2 = (targetMode == 2) && nextState;
        cfg.enabled3 = (targetMode == 3) && nextState;
        cfg.enabled4 = (targetMode == 4) && nextState;

        boolean closedMode5 = false;
        if (nextState && targetMode == 2 && cfg.enabled5) {
            cfg.enabled5 = false;
            closedMode5 = true;
        }

        boolean changed = syncHotbarToDefaultAndActiveModes(client);

        if (nextState && targetMode == 3) {
            int swordSlot = findSwordOrAxeSlot(player);
            if (swordSlot >= 0 && !isSwordOrAxe(player.getMainHandItem())) {
                syncSlotToServer(client, swordSlot);
            }
        }

        if (nextState && !isPresetElytraMode(getPresetName(targetMode))) {
            pendingChestplateRestoreOnLand = true;
        }

        onPresetToggled(client, getPresetName(targetMode), nextState, true, changed, closedMode5);
    }

    private void handleMode5Toggle(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return;

        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean nextState = !cfg.enabled5;
        cfg.enabled5 = nextState;

        if (nextState && cfg.enabled2) {
            cfg.enabled2 = false;
        }

        boolean changed = syncHotbarToDefaultAndActiveModes(client);
        if (nextState) {
            pendingChestplateRestoreOnLand = true;
        }

        onPresetToggled(client, cfg.name5, nextState, false, changed, false);
    }

    private boolean syncHotbarToDefaultAndActiveModes(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null || !client.mouseHandler.isMouseGrabbed()) return false;

        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean changed = false;

        boolean mode5Active = cfg.enabled5;
        int bowSlot = (cfg.bowSlot5 >= 1 && cfg.bowSlot5 <= 9) ? (cfg.bowSlot5 - 1) : 2;
        int railSlot = (cfg.railSlot5 >= 1 && cfg.railSlot5 <= 9) ? (cfg.railSlot5 - 1) : 5;
        int cartSlot = (cfg.tntCartSlot5 >= 1 && cfg.tntCartSlot5 <= 9) ? (cfg.tntCartSlot5 - 1) : 6;

        // 1. 先按当前选中的自定义默认配装（1 或 2）同步 9 个格位
        for (int i = 0; i < 9; i++) {
            if (mode5Active && (i == bowSlot || i == railSlot || i == cartSlot)) {
                continue;
            }
            LoadoutItem desired = cfg.getLoadoutItem(cfg.activeLoadout, i);
            Predicate<ItemStack> matcher = getMatcherForLoadoutItem(desired);
            if (matcher != null) {
                if (desired == LoadoutItem.MACE_BREACH || desired == LoadoutItem.MACE_DENSITY) {
                    changed |= ensureItemInSlotFromBackpack(client, i, matcher)
                            || ensureItemInSlotFromBackpack(client, i, s -> s.is(Items.MACE));
                } else {
                    changed |= ensureItemInSlotFromBackpack(client, i, matcher);
                }
            }
        }

        // 2. Mode 5 覆盖弓/铁轨/TNT矿车
        if (mode5Active) {
            changed |= ensureItemInSlotFromBackpack(client, bowSlot, s -> s.is(Items.BOW));
            changed |= ensureItemInSlotFromBackpack(client, railSlot, this::isRailItem);
            changed |= ensureItemInSlotFromBackpack(client, cartSlot, s -> s.is(Items.TNT_MINECART));
        }

        // 3. 当前战斗模式武器同步
        if (cfg.enabled1) {
            changed |= ensureModeWeaponsAvailable(client, 1);
        } else if (cfg.enabled2) {
            changed |= ensureModeWeaponsAvailable(client, 2);
        } else if (cfg.enabled3) {
            changed |= ensureModeWeaponsAvailable(client, 3);
        } else if (cfg.enabled4) {
            changed |= ensureModeWeaponsAvailable(client, 4);
        }

        return changed;
    }

    private boolean ensureModeWeaponsAvailable(Minecraft client, int modeIndex) {
        LocalPlayer player = client.player;
        if (player == null) return false;
        Inventory inv = player.getInventory();
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean changed = false;

        if (modeIndex == 1) {
            if (findInHotbar(inv, this::isSpearItem) < 0) {
                int slotA = Mth.clamp(cfg.primarySlot1 - 1, 0, 8);
                changed |= ensureItemInSlotFromBackpack(client, slotA, this::isSpearItem);
            }
            int slotB = Mth.clamp(cfg.secondarySlot1 - 1, 0, 8);
            if (!inv.getItem(slotB).is(Items.WIND_CHARGE)) {
                changed |= ensureItemInSlotFromBackpack(client, slotB, s -> s.is(Items.WIND_CHARGE));
            }
        } else if (modeIndex == 2) {
            int slotB = Mth.clamp(cfg.secondarySlot2 - 1, 0, 8);
            changed |= ensurePreferredMaceInSlot(client, slotB, "density");
        } else if (modeIndex == 3) {
            if (findInHotbar(inv, this::isSwordOrAxe) < 0) {
                int slotA = Mth.clamp(cfg.primarySlot3 - 1, 0, 8);
                changed |= ensureItemInSlotFromBackpack(client, slotA, this::isSwordOrAxe);
            }
            int slotB = Mth.clamp(cfg.secondarySlot3 - 1, 0, 8);
            changed |= ensurePreferredMaceInSlot(client, slotB, "breach");
        } else if (modeIndex == 4) {
            if (findInHotbar(inv, s -> s.is(Items.TRIDENT)) < 0) {
                int slotA = Mth.clamp(cfg.primarySlot4 - 1, 0, 8);
                changed |= ensureItemInSlotFromBackpack(client, slotA, s -> s.is(Items.TRIDENT));
            }
            int slotB = Mth.clamp(cfg.secondarySlot4 - 1, 0, 8);
            changed |= ensurePreferredMaceInSlot(client, slotB, "density");
        }
        return changed;
    }

    private boolean ensurePreferredMaceInSlot(Minecraft client, int targetHotbarSlot, String preferredEnchant) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null || targetHotbarSlot < 0 || targetHotbarSlot >= 9) {
            return false;
        }
        Inventory inv = player.getInventory();
        ItemStack current = inv.getItem(targetHotbarSlot);
        if (current.is(Items.MACE) && getEnchantmentLevel(current, preferredEnchant) > 0) {
            return false;
        }

        if (ensureItemInSlotFromBackpack(client, targetHotbarSlot,
                s -> s.is(Items.MACE) && getEnchantmentLevel(s, preferredEnchant) > 0)) {
            return true;
        }

        if (!current.is(Items.MACE)) {
            return ensureItemInSlotFromBackpack(client, targetHotbarSlot, s -> s.is(Items.MACE));
        }
        return false;
    }

    private boolean ensureItemInSlotFromBackpack(Minecraft client, int targetHotbarSlot, Predicate<ItemStack> matcher) {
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

        clickContainerSlot(client, syncId, backpackSlot, 0, ContainerInput.PICKUP);
        clickContainerSlot(client, syncId, hotbarContainerSlot, 0, ContainerInput.PICKUP);
        if (!player.inventoryMenu.getCarried().isEmpty()) {
            clickContainerSlot(client, syncId, backpackSlot, 0, ContainerInput.PICKUP);
        }
        return true;
    }

    private String getPresetName(int presetIndex) {
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        return switch (presetIndex) {
            case 1 -> cfg.name1;
            case 2 -> cfg.name2;
            case 3 -> cfg.name3;
            case 4 -> cfg.name4;
            case 5 -> cfg.name5;
            default -> "预设";
        };
    }

    // =========================================================================
    //  智能自动落地水 (Auto MLG)
    //  - 跳过可含水方块（树叶、楼梯、栅栏等），但允许半砖 (SlabBlock) 正常放水
    //  - 紧急情况检测：只监测俯仰角 XRot 快速向下转动，立刻无视连招保护准备落地水
    //  - 可自定义空中静止/无操作接管时间阈值 (cfg.autoMlgIdleOverrideTicks)
    //  - 高空动态检测距离 (5.5 ~ 9.5 格)，防高速下落穿模
    //  - 落点水平距离 <= 1.8 格才放水
    // =========================================================================

    private void tickAutoMlg(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.level == null || client.gameMode == null) {
            resetAutoMlgState();
            return;
        }
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;

        if (autoMlgStage == 1) {
            autoMlgTimer++;
            ItemStack toolStack = (autoMlgToolSlot >= 0 && autoMlgToolSlot < 9)
                    ? player.getInventory().getItem(autoMlgToolSlot)
                    : ItemStack.EMPTY;

            if (toolStack.is(Items.WATER_BUCKET)) {
                restoreAutoMlgSlot(client);
                resetAutoMlgState();
                return;
            }

            if (!toolStack.is(Items.BUCKET)) {
                resetAutoMlgState();
                return;
            }

            boolean safeToPickup = autoMlgTimer >= 2 && autoMlgTimer <= 12
                    && (player.isInWater() || player.onGround());
            if (safeToPickup && autoMlgPlacedPos != null) {
                syncSlotToServer(client, autoMlgToolSlot);
                client.gameMode.useItem(player, InteractionHand.MAIN_HAND);
            }
            return;
        } else if (autoMlgStage == 2) {
            autoMlgTimer++;
            if (autoMlgTimer >= 2) {
                restoreAutoMlgSlot(client);
                resetAutoMlgState();
            }
            return;
        }

        if (player.onGround() || player.isInWater() || player.isInLava()) {
            spearDashSafeTicks = 0;
        } else {
            int spearConfiguredSlot = Mth.clamp(cfg.primarySlot1 - 1, 0, 8);
            int windConfiguredSlot = Mth.clamp(cfg.secondarySlot1 - 1, 0, 8);
            int selected = player.getInventory().getSelectedSlot();
            ItemStack mainHand = player.getMainHandItem();

            boolean inMode1CombatItem = isSpearItem(mainHand)
                    || mainHand.is(Items.WIND_CHARGE)
                    || mainHand.is(Items.MACE)
                    || (cfg.enabled1 && (selected == spearConfiguredSlot || selected == windConfiguredSlot));

            if (cfg.enabled1 && inMode1CombatItem) {
                spearDashSafeTicks = 16;
            } else if (spearDashSafeTicks > 0) {
                spearDashSafeTicks--;
            }
        }

        // 紧急情况检测：只监测俯仰角 XRot 快速向下转动
        float currentYaw = player.getYRot();
        float currentPitch = player.getXRot();
        float pitchDeltaDown = currentPitch - lastMlgPitch;

        if (player.onGround() || player.isInWater() || player.isInLava()) {
            emergencyLookDownTicks = 0;
        } else if (pitchDeltaDown >= 18.0f && currentPitch >= 45.0f) {
            emergencyLookDownTicks = 20;
        } else if (emergencyLookDownTicks > 0) {
            emergencyLookDownTicks--;
        }

        boolean hasAnyAction = player.onGround()
                || player.isInWater()
                || player.isInLava()
                || client.options.keyAttack.isDown()
                || client.options.keyUse.isDown()
                || client.options.keyJump.isDown()
                || client.options.keyUp.isDown()
                || client.options.keyDown.isDown()
                || client.options.keyLeft.isDown()
                || client.options.keyRight.isDown()
                || Math.abs(currentYaw - lastMlgYaw) > 0.35f
                || Math.abs(currentPitch - lastMlgPitch) > 0.35f;

        lastMlgYaw = currentYaw;
        lastMlgPitch = currentPitch;

        if (hasAnyAction) {
            airIdleTicks = 0;
        } else {
            airIdleTicks++;
        }
        int idleThreshold = Mth.clamp(cfg.autoMlgIdleOverrideTicks, 1, 40);
        boolean isIdleOverride = airIdleTicks >= idleThreshold;
        boolean forceMlgOverride = isIdleOverride || emergencyLookDownTicks > 0;

        if (!cfg.autoMlgEnabled || !client.mouseHandler.isMouseGrabbed()) return;
        if (player.isFallFlying() || riptideBoostWindowTicks > 0 || comboStage != 0 || tntCartStage != 0 || supplyMode != 0) {
            return;
        }

        if (!forceMlgOverride) {
            if (spearDashSafeTicks > 0) {
                return;
            }
            if (player.getMainHandItem().is(Items.MACE) || isSpearItem(player.getMainHandItem())) {
                return;
            }
            if (cfg.enabled1 && player.getMainHandItem().is(Items.WIND_CHARGE)) {
                return;
            }
        }

        if (player.onGround() || player.isInWater() || player.isInLava() || player.getAbilities().flying) {
            return;
        }
        if (player.getDeltaMovement().y >= -0.25) return;

        double fallSpeed = Math.abs(player.getDeltaMovement().y);
        double dynamicCheckDist = Mth.clamp(5.5 + fallSpeed * 2.0, 5.5, 9.5);
        BlockHitResult groundHit = findGroundBelowPlayer(client, player, dynamicCheckDist);
        if (groundHit == null) return;

        double remainingDist = Math.max(0.0, player.getY() - (groundHit.getBlockPos().getY() + 1.0));
        float estimatedDamage = estimateFallDamage(player, remainingDist);
        if (estimatedDamage < 0.5f) return;

        // 4.5 视角落点校验 + 跳过可含水方块（但允许半砖 SlabBlock）
        if (!(client.hitResult instanceof BlockHitResult aimedHit) || aimedHit.getType() != HitResult.Type.BLOCK) {
            return;
        }

        BlockState aimedState = client.level.getBlockState(aimedHit.getBlockPos());
        if (aimedState.hasProperty(BlockStateProperties.WATERLOGGED)
                && !aimedState.getValue(BlockStateProperties.WATERLOGGED)
                && !(aimedState.getBlock() instanceof SlabBlock)) {
            return;
        }

        BlockPos placePos = aimedHit.getBlockPos().relative(aimedHit.getDirection());
        BlockState placeState = client.level.getBlockState(placePos);
        if (placeState.hasProperty(BlockStateProperties.WATERLOGGED)
                && !placeState.getValue(BlockStateProperties.WATERLOGGED)
                && !(placeState.getBlock() instanceof SlabBlock)) {
            return;
        }

        double dx = (placePos.getX() + 0.5) - player.getX();
        double dz = (placePos.getZ() + 0.5) - player.getZ();
        double horizontalDistSq = dx * dx + dz * dz;
        if (horizontalDistSq > 3.24) { // 1.8 * 1.8
            return;
        }

        boolean isNetherLike = client.level.dimension() == Level.NETHER;
        if (isNetherLike) {
            if (tryUseHotbarOrBackpackItem(client, s -> s.is(Items.POWDER_SNOW_BUCKET), aimedHit, 2, false)) {
                return;
            }
            if (tryUseHotbarOrBackpackItem(client, s -> s.is(Items.COBWEB), aimedHit, 2, true)) {
                return;
            }
            return;
        }

        tryUseHotbarOrBackpackItem(client, s -> s.is(Items.WATER_BUCKET), aimedHit, 1, false);
    }

    private boolean tryUseHotbarOrBackpackItem(Minecraft client, Predicate<ItemStack> matcher,
                                               BlockHitResult groundHit, int nextStage, boolean isBlockItem) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null) return false;
        Inventory inv = player.getInventory();
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;

        int hotbarSlot = findInHotbar(inv, matcher);
        int backpackSlot = -1;
        if (hotbarSlot < 0) {
            backpackSlot = findInBackpack(inv, matcher);
            if (backpackSlot < 0) return false;
        }

        autoMlgOriginalSlot = inv.getSelectedSlot();
        autoMlgUsedBlockPlace = isBlockItem;

        if (hotbarSlot >= 0) {
            autoMlgToolSlot = hotbarSlot;
            autoMlgSwappedBackpackSlot = -1;
        } else {
            int tempSlot = (cfg.supplyHotbarSlot >= 1 && cfg.supplyHotbarSlot <= 9)
                    ? (cfg.supplyHotbarSlot - 1)
                    : autoMlgOriginalSlot;
            swapBackpackAndHotbarSlot(client, backpackSlot, tempSlot);
            autoMlgToolSlot = tempSlot;
            autoMlgSwappedBackpackSlot = backpackSlot;
        }

        syncSlotToServer(client, autoMlgToolSlot);

        if (isBlockItem) {
            client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, groundHit);
        } else {
            client.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        }

        autoMlgPlacedPos = groundHit.getBlockPos().relative(groundHit.getDirection());
        autoMlgStage = nextStage;
        autoMlgTimer = 0;
        return true;
    }

    private void restoreAutoMlgSlot(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return;
        if (autoMlgSwappedBackpackSlot >= 0 && autoMlgToolSlot >= 0) {
            swapBackpackAndHotbarSlot(client, autoMlgSwappedBackpackSlot, autoMlgToolSlot);
        }
        if (autoMlgOriginalSlot >= 0 && autoMlgOriginalSlot < 9) {
            syncSlotToServer(client, autoMlgOriginalSlot);
        }
    }

    private static void resetAutoMlgState() {
        autoMlgStage = 0;
        autoMlgTimer = 0;
        autoMlgOriginalSlot = -1;
        autoMlgToolSlot = -1;
        autoMlgSwappedBackpackSlot = -1;
        autoMlgPlacedPos = null;
        autoMlgUsedBlockPlace = false;
        spearDashSafeTicks = 0;
        airIdleTicks = 0;
        emergencyLookDownTicks = 0;
    }

    private float estimateFallDamage(LocalPlayer player, double remainingDistToGround) {
        double totalFallDist = player.fallDistance + remainingDistToGround;
        if (totalFallDist <= 3.0) return 0.0f;

        float damage = (float) (totalFallDist - 3.0);

        int epf = 0;
        EquipmentSlot[] armorSlots = {
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
        };
        for (EquipmentSlot slot : armorSlots) {
            ItemStack piece = player.getItemBySlot(slot);
            if (piece.isEmpty()) continue;
            int ff = getEnchantmentLevel(piece, "feather_falling");
            int prot = getEnchantmentLevel(piece, "protection");
            epf += ff * 3 + prot;
        }
        epf = Math.min(20, epf);
        if (epf > 0) {
            damage *= (1.0f - (epf * 0.04f));
        }

        var resistance = player.getEffect(MobEffects.RESISTANCE);
        if (resistance != null) {
            int amp = resistance.getAmplifier() + 1;
            float resReduction = Math.min(0.8f, amp * 0.2f);
            damage *= (1.0f - resReduction);
        }

        return damage;
    }

    private BlockHitResult findGroundBelowPlayer(Minecraft client, LocalPlayer player, double maxCheckDist) {
        if (client.level == null) return null;
        BlockPos start = player.blockPosition();
        int maxSteps = Mth.ceil(maxCheckDist);
        for (int i = 1; i <= maxSteps; i++) {
            BlockPos checkPos = start.below(i);
            if (!client.level.getBlockState(checkPos).getCollisionShape(client.level, checkPos).isEmpty()) {
                double distToTop = player.getY() - (checkPos.getY() + 1.0);
                if (distToTop >= 0.0 && distToTop <= maxCheckDist) {
                    return new BlockHitResult(
                            new Vec3(player.getX(), checkPos.getY() + 1.0, player.getZ()),
                            Direction.UP,
                            checkPos,
                            false
                    );
                }
            }
        }
        return null;
    }

    // =========================================================================
    //  极简像素 3D 微光头顶血条 HUD
    // =========================================================================

    private static double getMaxAllowedHudDistance(LivingEntity entity) {
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        if (entity instanceof Player) {
            return Math.max(1.0, cfg.playerHealthBarRange);
        }
        return Math.max(1.0, cfg.mobHealthBarRange);
    }

    private void updateHudTrackedTarget(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.level == null) {
            hudTrackedTarget = null;
            return;
        }

        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        double maxSearchDist = Math.max(Math.max(1.0, cfg.playerHealthBarRange), Math.max(1.0, cfg.mobHealthBarRange));

        LivingEntity aimed = findDirectTargetWithSeparateRanges(client, player, maxSearchDist);
        if (aimed != null) {
            if (hudTrackedTarget != aimed) {
                hudTrackedTarget = aimed;
                float initRatio = Mth.clamp(aimed.getHealth() / Math.max(1.0f, aimed.getMaxHealth()), 0.0f, 1.0f);
                displayedHealthRatio = initRatio;
                damageTrailRatio = initRatio;
            }
            hudHoldTicks = 12;
        } else if (hudHoldTicks > 0) {
            hudHoldTicks--;
            double allowedDist = (hudTrackedTarget != null) ? getMaxAllowedHudDistance(hudTrackedTarget) : 0.0;
            if (hudHoldTicks == 0
                    || hudTrackedTarget == null
                    || !hudTrackedTarget.isAlive()
                    || hudTrackedTarget.isRemoved()
                    || player.distanceToSqr(hudTrackedTarget) > (allowedDist + 0.5) * (allowedDist + 0.5)) {
                hudTrackedTarget = null;
            }
        } else {
            hudTrackedTarget = null;
        }
    }

    private LivingEntity findDirectTargetWithSeparateRanges(Minecraft client, LocalPlayer player, double maxSearchDistance) {
        if (client.hitResult instanceof EntityHitResult directHit
                && directHit.getEntity() instanceof LivingEntity living
                && isValidHudTarget(player, living)) {
            double allowed = getMaxAllowedHudDistance(living);
            if (player.distanceToSqr(living) <= allowed * allowed) {
                return living;
            }
        }

        Vec3 eyePos = player.getEyePosition(1.0f);
        Vec3 lookVec = player.getViewVector(1.0f).normalize();
        Vec3 endPos = eyePos.add(lookVec.scale(maxSearchDistance));
        AABB searchBox = player.getBoundingBox().expandTowards(lookVec.scale(maxSearchDistance)).inflate(0.5);

        EntityHitResult rayHit = ProjectileUtil.getEntityHitResult(
                player,
                eyePos,
                endPos,
                searchBox,
                e -> {
                    if (!(e instanceof LivingEntity living) || !isValidHudTarget(player, living)) {
                        return false;
                    }
                    double allowed = getMaxAllowedHudDistance(living);
                    return player.distanceToSqr(living) <= allowed * allowed;
                },
                maxSearchDistance * maxSearchDistance
        );
        if (rayHit != null && rayHit.getEntity() instanceof LivingEntity living) {
            return living;
        }
        return null;
    }

    private boolean isValidHudTarget(LocalPlayer player, LivingEntity living) {
        return living != player
                && living.isAlive()
                && !living.isRemoved()
                && !(living instanceof ArmorStand)
                && !living.isInvisibleTo(player);
    }

    public static void renderTargetHealthBarHud(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.gui.hud.isHidden() || hudTrackedTarget == null) return;
        if (!hudTrackedTarget.isAlive() || hudTrackedTarget.isRemoved()) return;

        LivingEntity target = hudTrackedTarget;
        double allowedDist = getMaxAllowedHudDistance(target);
        if (client.player.distanceToSqr(target) > (allowedDist + 0.5) * (allowedDist + 0.5)) return;

        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(true);

        double targetX = Mth.lerp(partialTick, target.xo, target.getX());
        double targetY = Mth.lerp(partialTick, target.yo, target.getY()) + target.getBbHeight() + 0.42;
        double targetZ = Mth.lerp(partialTick, target.zo, target.getZ());

        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();

        float[] projected = projectWorldToScreen(client, targetX, targetY, targetZ, screenWidth, screenHeight, partialTick);
        if (projected == null) return;

        float screenX = projected[0];
        float screenY = projected[1];
        float distance = projected[2];

        float maxHealth = Math.max(1.0f, target.getMaxHealth());
        float curHealth = Mth.clamp(target.getHealth(), 0.0f, maxHealth);
        float actualRatio = curHealth / maxHealth;

        displayedHealthRatio = Mth.lerp(0.24f, displayedHealthRatio, actualRatio);
        if (damageTrailRatio < displayedHealthRatio) {
            damageTrailRatio = displayedHealthRatio;
        } else {
            damageTrailRatio = Mth.lerp(0.09f, damageTrailRatio, displayedHealthRatio);
        }

        float distScale = Mth.clamp(6.2f / Math.max(3.5f, distance + 2.0f), 0.38f, 1.08f);

        int barWidth = Math.max(18, Math.round(46 * distScale));
        int barHeight = (distScale >= 0.72f) ? 4 : (distScale >= 0.52f ? 3 : 2);
        boolean isCompactFar = distScale < 0.62f;

        int barX = Math.round(screenX - barWidth / 2.0f);
        int barY = Math.round(screenY - barHeight - (isCompactFar ? 6 : 4));

        barX = Mth.clamp(barX, 14, screenWidth - barWidth - 18);
        barY = Mth.clamp(barY, 8, screenHeight - 24);

        boolean hasArmor = target.getArmorValue() > 0 || hasAnyArmorEquipped(target);
        int armorBorderRgb = getArmorMaterialBorderColor(target);

        if (hasArmor && armorBorderRgb != 0) {
            int subtleGlow = (armorBorderRgb & 0x00FFFFFF) | 0x36000000;
            int brightTopBorder = lightenRgb(armorBorderRgb, 0.25f) | 0xFF000000;
            int midSideBorder = (armorBorderRgb & 0x00FFFFFF) | 0xFF000000;
            int darkBottomBorder = darkenRgb(armorBorderRgb, 0.28f) | 0xFF000000;

            if (!isCompactFar) {
                graphics.fill(barX - 3, barY - 3, barX + barWidth + 3, barY + barHeight + 3, subtleGlow);
                graphics.fill(barX - 2, barY - 2, barX + barWidth + 2, barY - 1, brightTopBorder);
                graphics.fill(barX - 2, barY + barHeight + 1, barX + barWidth + 2, barY + barHeight + 2, darkBottomBorder);
                graphics.fill(barX - 2, barY - 1, barX - 1, barY + barHeight + 1, midSideBorder);
                graphics.fill(barX + barWidth + 1, barY - 1, barX + barWidth + 2, barY + barHeight + 1, midSideBorder);
            } else {
                graphics.fill(barX - 1, barY - 1, barX + barWidth + 1, barY, brightTopBorder);
                graphics.fill(barX - 1, barY + barHeight, barX + barWidth + 1, barY + barHeight + 1, darkBottomBorder);
                graphics.fill(barX - 1, barY, barX, barY + barHeight, midSideBorder);
                graphics.fill(barX + barWidth, barY, barX + barWidth + 1, barY + barHeight, midSideBorder);
            }
        } else {
            int pad = isCompactFar ? 1 : 2;
            graphics.fill(barX - pad, barY - pad, barX + barWidth + pad, barY + barHeight + pad, 0xCC18181B);
        }

        if (!isCompactFar) {
            graphics.fill(barX - 1, barY - 1, barX + barWidth + 1, barY + barHeight + 1, 0xE6111317);
        }
        graphics.fill(barX, barY, barX + barWidth, barY + barHeight, 0xCC1E2229);

        int trailWidth = Math.round(barWidth * Mth.clamp(damageTrailRatio, 0.0f, 1.0f));
        if (trailWidth > 0) {
            graphics.fill(barX, barY, barX + trailWidth, barY + barHeight, 0xCCFFFFFF);
        }

        int fillWidth = Math.round(barWidth * Mth.clamp(displayedHealthRatio, 0.0f, 1.0f));
        if (fillWidth > 0) {
            int mainColor;
            int topHighlight;
            int bottomShadow;

            if (hasArmor) {
                mainColor = 0xFFB8C0C8;
                topHighlight = 0xFFE2E8F0;
                bottomShadow = 0xFF7D8590;
            } else if (displayedHealthRatio > 0.5f) {
                mainColor = lerpRgbColor(0xFFEAB308, 0xFF22C55E, (displayedHealthRatio - 0.5f) * 2.0f);
                topHighlight = lightenRgb(mainColor, 0.28f) | 0xFF000000;
                bottomShadow = darkenRgb(mainColor, 0.28f) | 0xFF000000;
            } else {
                mainColor = lerpRgbColor(0xFFEF4444, 0xFFEAB308, displayedHealthRatio * 2.0f);
                topHighlight = lightenRgb(mainColor, 0.28f) | 0xFF000000;
                bottomShadow = darkenRgb(mainColor, 0.28f) | 0xFF000000;
            }

            graphics.fill(barX, barY, barX + fillWidth, barY + barHeight, mainColor);
            if (barHeight >= 3) {
                graphics.fill(barX, barY, barX + fillWidth, barY + 1, topHighlight);
                graphics.fill(barX, barY + barHeight - 1, barX + fillWidth, barY + barHeight, bottomShadow);
            }
        }

        int displayHpInt = Math.max(1, Mth.ceil(curHealth));
        if (curHealth <= 0.0f) displayHpInt = 0;

        if (!isCompactFar) {
            drawMiniHeart(graphics, barX - 8, barY, hasArmor);
            graphics.text(client.font, String.valueOf(displayHpInt), barX + barWidth + 4, barY - 2, 0xFFFFFFFF, true);
        } else {
            drawTinyHeart(graphics, barX - 5, barY, hasArmor);
            var pose = graphics.pose();
            pose.pushMatrix();
            float textScale = Mth.clamp(distScale * 1.25f, 0.58f, 0.85f);
            pose.translate(barX + barWidth + 3, barY - 1);
            pose.scale(textScale, textScale);
            graphics.text(client.font, String.valueOf(displayHpInt), 0, 0, 0xFFFFFFFF, true);
            pose.popMatrix();
        }
    }

    private static float[] projectWorldToScreen(Minecraft client, double worldX, double worldY, double worldZ,
                                                int screenWidth, int screenHeight, float partialTick) {
        LocalPlayer player = client.player;
        if (player == null) return null;

        Vec3 camPos = player.getEyePosition(partialTick);

        double dx = worldX - camPos.x;
        double dy = worldY - camPos.y;
        double dz = worldZ - camPos.z;
        float distance = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);

        Vec3 forward = player.getViewVector(partialTick).normalize();
        Vec3 worldUp = new Vec3(0.0, 1.0, 0.0);
        Vec3 right = forward.cross(worldUp);
        if (right.lengthSqr() < 1.0E-6) {
            right = new Vec3(1.0, 0.0, 0.0);
        } else {
            right = right.normalize();
        }
        Vec3 up = right.cross(forward).normalize();

        double zCam = dx * forward.x + dy * forward.y + dz * forward.z;
        if (zCam <= 0.05) {
            return null;
        }
        double xCam = dx * right.x + dy * right.y + dz * right.z;
        double yCam = dx * up.x + dy * up.y + dz * up.z;

        double fovDegrees = client.options.fov().get();
        if (player.isScoping()) {
            fovDegrees *= 0.1;
        }
        double tanHalfFov = Math.tan(Math.toRadians(fovDegrees * 0.5));
        double aspect = (double) screenWidth / Math.max(1.0, (double) screenHeight);

        double ndcX = xCam / (zCam * tanHalfFov * aspect);
        double ndcY = yCam / (zCam * tanHalfFov);

        float sx = (float) ((ndcX + 1.0) * 0.5 * screenWidth);
        float sy = (float) ((1.0 - ndcY) * 0.5 * screenHeight);
        return new float[]{sx, sy, distance};
    }

    private static void drawMiniHeart(GuiGraphicsExtractor graphics, int x, int y, boolean silverTrim) {
        int border = silverTrim ? 0xFFD8E2EC : 0xFF141414;
        graphics.fill(x + 1, y, x + 2, y + 1, border);
        graphics.fill(x + 3, y, x + 4, y + 1, border);
        graphics.fill(x, y + 1, x + 5, y + 3, border);
        graphics.fill(x + 1, y + 3, x + 4, y + 4, border);
        graphics.fill(x + 2, y + 4, x + 3, y + 5, border);

        graphics.fill(x + 1, y + 1, x + 2, y + 2, 0xFFE52525);
        graphics.fill(x + 3, y + 1, x + 4, y + 2, 0xFFE52525);
        graphics.fill(x + 1, y + 2, x + 4, y + 3, 0xFFC91A1A);
        graphics.fill(x + 2, y + 3, x + 3, y + 4, 0xFFA81212);
    }

    private static void drawTinyHeart(GuiGraphicsExtractor graphics, int x, int y, boolean silverTrim) {
        int border = silverTrim ? 0xFFD8E2EC : 0xFF141414;
        graphics.fill(x, y, x + 3, y + 2, border);
        graphics.fill(x + 1, y + 2, x + 2, y + 3, border);
        graphics.fill(x, y, x + 1, y + 1, 0xFFE52525);
        graphics.fill(x + 2, y, x + 3, y + 1, 0xFFE52525);
        graphics.fill(x + 1, y + 1, x + 2, y + 2, 0xFFC91A1A);
    }

    private static boolean hasAnyArmorEquipped(LivingEntity entity) {
        return !entity.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                || !entity.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                || !entity.getItemBySlot(EquipmentSlot.LEGS).isEmpty()
                || !entity.getItemBySlot(EquipmentSlot.FEET).isEmpty();
    }

    private static int getArmorMaterialBorderColor(LivingEntity entity) {
        EquipmentSlot[] slots = new EquipmentSlot[]{
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
        };
        int bestRank = 0;
        int bestColor = 0;

        for (EquipmentSlot slot : slots) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (id == null) continue;
            String path = id.getPath();

            int rank = 0;
            int color = 0;
            if (path.startsWith("netherite_")) {
                rank = 6;
                color = 0xA855F7;
            } else if (path.startsWith("diamond_")) {
                rank = 5;
                color = 0x22D3EE;
            } else if (path.startsWith("iron_")) {
                rank = 4;
                color = 0x60A5FA;
            } else if (path.startsWith("golden_")) {
                rank = 3;
                color = 0xFACC15;
            } else if (path.startsWith("copper_")) {
                rank = 2;
                color = 0xEA7B3C;
            } else if (path.startsWith("chainmail_")) {
                rank = 2;
                color = 0x2DD4BF;
            } else if (path.startsWith("leather_") || stack.is(Items.TURTLE_HELMET)) {
                rank = 1;
                color = 0xD97736;
            }

            if (rank > bestRank) {
                bestRank = rank;
                bestColor = color;
            }
        }
        return bestColor;
    }

    private static int lightenRgb(int rgb, float amount) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        r = Mth.clamp(Math.round(r + (255 - r) * amount), 0, 255);
        g = Mth.clamp(Math.round(g + (255 - g) * amount), 0, 255);
        b = Mth.clamp(Math.round(b + (255 - b) * amount), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    private static int darkenRgb(int rgb, float amount) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        r = Mth.clamp(Math.round(r * (1.0f - amount)), 0, 255);
        g = Mth.clamp(Math.round(g * (1.0f - amount)), 0, 255);
        b = Mth.clamp(Math.round(b * (1.0f - amount)), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    private static int lerpRgbColor(int colorStart, int colorEnd, float t) {
        float clamped = Mth.clamp(t, 0.0f, 1.0f);
        int r1 = (colorStart >> 16) & 0xFF;
        int g1 = (colorStart >> 8) & 0xFF;
        int b1 = colorStart & 0xFF;

        int r2 = (colorEnd >> 16) & 0xFF;
        int g2 = (colorEnd >> 8) & 0xFF;
        int b2 = colorEnd & 0xFF;

        int r = Math.round(r1 + (r2 - r1) * clamped);
        int g = Math.round(g1 + (g2 - g1) * clamped);
        int b = Math.round(b1 + (b2 - b1) * clamped);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    // =========================================================================
    //  智能低耐久 / 残血预警 + 单击热键切食物/经验瓶与自动还原
    // =========================================================================

    private void tickEmergencyAlertAndSupply(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return;
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;

        if (supplyMode == 1) {
            boolean healthFull = player.getHealth() >= player.getMaxHealth() - 0.5f;
            boolean hasAnyFoodLeft = hasAnyEmergencyFood(player);
            if (healthFull || !hasAnyFoodLeft) {
                restoreAfterEmergencySupply(client, healthFull ? "§a血量已回满，已自动切回原装备" : "§e食物已用完，已自动切回原装备");
            }
            return;
        } else if (supplyMode == 2) {
            boolean armorHealthy = areAllEquipmentsAbovePercent(player, cfg.healthyDurabilityPercent);
            boolean hasXpLeft = hasAnyItem(player, s -> s.is(Items.EXPERIENCE_BOTTLE));
            if (armorHealthy || !hasXpLeft) {
                restoreAfterEmergencySupply(client,
                        armorHealthy
                                ? "§a装备耐久已恢复至 " + cfg.healthyDurabilityPercent + "%+，已自动切回原装备"
                                : "§e经验瓶已用完，已自动切回原装备");
            }
            return;
        }

        if (!cfg.emergencyAlertEnabled) return;

        if (alertCooldownTicks > 0) {
            alertCooldownTicks--;
            return;
        }

        String keyName = InputConstants.Type.KEYBOARD.getOrCreate(cfg.emergencyKey).getDisplayName().getString().toUpperCase();
        boolean isLowHealth = player.getHealth() <= cfg.lowHealthHearts * 2.0f;
        LowDurabilityInfo lowGear = findLowestDurabilityGear(player, cfg.lowDurabilityPercent);

        if (isLowHealth && lowGear != null) {
            float hearts = player.getHealth() / 2.0f;
            sendOverlay(player, Component.literal(
                    String.format("§c§l⚠ 残血(%.1f心) + %s 仅剩 %d%%！§e单击 [%s] 优先切食物回血",
                            hearts, lowGear.name, lowGear.percent, keyName)
            ));
            alertCooldownTicks = 18;
        } else if (isLowHealth) {
            float hearts = player.getHealth() / 2.0f;
            sendOverlay(player, Component.literal(
                    String.format("§c§l⚠ 生命值过低 (%.1f 颗心)！§e单击 [%s] 切换食物回血", hearts, keyName)
            ));
            alertCooldownTicks = 18;
        } else if (lowGear != null) {
            sendOverlay(player, Component.literal(
                    String.format("§c§l⚠ 装备快爆了: %s 仅剩 %d%% 耐久！§e单击 [%s] 切换经验瓶修补",
                            lowGear.name, lowGear.percent, keyName)
            ));
            alertCooldownTicks = 18;
        }
    }

    private void onEmergencySupplyKeyPressed(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null) return;
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;

        if (supplyMode != 0) {
            restoreAfterEmergencySupply(client, "§e已手动取消补给，切回原装备");
            return;
        }

        boolean isLowHealth = player.getHealth() <= cfg.lowHealthHearts * 2.0f;
        boolean needHealth = isLowHealth || player.getHealth() < player.getMaxHealth() - 1.0f;
        LowDurabilityInfo lowGear = findLowestDurabilityGear(player, cfg.lowDurabilityPercent);
        boolean needRepair = lowGear != null || !areAllEquipmentsAbovePercent(player, cfg.healthyDurabilityPercent);

        if (isLowHealth || (needHealth && hasAnyEmergencyFood(player) && lowGear == null)) {
            if (activateSupplyItem(client, 1)) {
                return;
            }
        }

        if (needRepair) {
            if (activateSupplyItem(client, 2)) {
                return;
            }
        }

        if (needHealth && activateSupplyItem(client, 1)) {
            return;
        }

        sendOverlay(player, Component.literal("§7[应急补给] 当前状态健康或背包无可用补给品"));
    }

    private boolean activateSupplyItem(Minecraft client, int targetMode) {
        LocalPlayer player = client.player;
        if (player == null) return false;
        Inventory inv = player.getInventory();
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;

        int foundHotbarSlot = -1;
        int foundBackpackSlot = -1;

        if (targetMode == 1) {
            // 第 1 优先级：附魔金苹果
            foundHotbarSlot = findInHotbar(inv, s -> s.is(Items.ENCHANTED_GOLDEN_APPLE));
            if (foundHotbarSlot < 0) {
                foundBackpackSlot = findInBackpack(inv, s -> s.is(Items.ENCHANTED_GOLDEN_APPLE));
            }
            // 第 2 优先级：金苹果
            if (foundHotbarSlot < 0 && foundBackpackSlot < 0) {
                foundHotbarSlot = findInHotbar(inv, s -> s.is(Items.GOLDEN_APPLE));
                if (foundHotbarSlot < 0) {
                    foundBackpackSlot = findInBackpack(inv, s -> s.is(Items.GOLDEN_APPLE));
                }
            }
            // 第 3 优先级：金胡萝卜
            if (foundHotbarSlot < 0 && foundBackpackSlot < 0) {
                foundHotbarSlot = findInHotbar(inv, s -> s.is(Items.GOLDEN_CARROT));
                if (foundHotbarSlot < 0) {
                    foundBackpackSlot = findInBackpack(inv, s -> s.is(Items.GOLDEN_CARROT));
                }
            }
            // 第 4 优先级：自动在快捷栏和背包里找最高饱和度的食物
            if (foundHotbarSlot < 0 && foundBackpackSlot < 0) {
                int bestSlot = findBestSaturationFoodSlot(inv);
                if (bestSlot >= 0 && bestSlot < 9) {
                    foundHotbarSlot = bestSlot;
                } else if (bestSlot >= 9) {
                    foundBackpackSlot = bestSlot;
                }
            }
        } else {
            foundHotbarSlot = findInHotbar(inv, s -> s.is(Items.EXPERIENCE_BOTTLE));
            if (foundHotbarSlot < 0) {
                foundBackpackSlot = findInBackpack(inv, s -> s.is(Items.EXPERIENCE_BOTTLE));
            }
        }

        if (foundHotbarSlot < 0 && foundBackpackSlot < 0) {
            return false;
        }

        resetCombo();
        supplyOriginalHotbarSlot = inv.getSelectedSlot();
        supplyMode = targetMode;

        if (foundHotbarSlot >= 0) {
            supplyTargetHotbarSlot = foundHotbarSlot;
            supplySwappedBackpackSlot = -1;
            syncSlotToServer(client, foundHotbarSlot);
            String itemName = inv.getItem(foundHotbarSlot).getHoverName().getString();
            sendOverlay(player, Component.literal("§a[应急补给] §f已直接切至快捷栏 " + (foundHotbarSlot + 1) + " 格: §e" + itemName));
            return true;
        }

        int targetSlot = (cfg.supplyHotbarSlot >= 1 && cfg.supplyHotbarSlot <= 9)
                ? (cfg.supplyHotbarSlot - 1)
                : supplyOriginalHotbarSlot;

        swapBackpackAndHotbarSlot(client, foundBackpackSlot, targetSlot);
        supplyTargetHotbarSlot = targetSlot;
        supplySwappedBackpackSlot = foundBackpackSlot;
        syncSlotToServer(client, targetSlot);

        String itemName = inv.getItem(targetSlot).getHoverName().getString();
        sendOverlay(player, Component.literal("§a[应急补给] §f已从背包调取 §e" + itemName + " §f至第 " + (targetSlot + 1) + " 格（完成后自动归位）"));
        return true;
    }

    private int findBestSaturationFoodSlot(Inventory inv) {
        int bestSlot = -1;
        float bestSaturation = -1.0f;
        int bestNutrition = -1;

        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) continue;
            FoodProperties food = stack.get(DataComponents.FOOD);
            if (food == null) continue;

            float sat = food.saturation();
            int nut = food.nutrition();
            if (sat > bestSaturation || (Float.compare(sat, bestSaturation) == 0 && nut > bestNutrition)) {
                bestSaturation = sat;
                bestNutrition = nut;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    private void restoreAfterEmergencySupply(Minecraft client, String tipMessage) {
        LocalPlayer player = client.player;
        if (player != null) {
            if (supplySwappedBackpackSlot >= 0 && supplyTargetHotbarSlot >= 0) {
                swapBackpackAndHotbarSlot(client, supplySwappedBackpackSlot, supplyTargetHotbarSlot);
            }
            if (supplyOriginalHotbarSlot >= 0 && supplyOriginalHotbarSlot < 9) {
                syncSlotToServer(client, supplyOriginalHotbarSlot);
            }
            sendOverlay(player, Component.literal(tipMessage));
        }
        resetEmergencySupplyState();
    }

    private static void resetEmergencySupplyState() {
        supplyMode = 0;
        supplyOriginalHotbarSlot = -1;
        supplyTargetHotbarSlot = -1;
        supplySwappedBackpackSlot = -1;
    }

    private void swapBackpackAndHotbarSlot(Minecraft client, int backpackSlot, int hotbarSlot) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null) return;
        int syncId = player.inventoryMenu.containerId;
        int hotbarContainerSlot = 36 + hotbarSlot;

        clickContainerSlot(client, syncId, backpackSlot, 0, ContainerInput.PICKUP);
        clickContainerSlot(client, syncId, hotbarContainerSlot, 0, ContainerInput.PICKUP);
        if (!player.inventoryMenu.getCarried().isEmpty()) {
            clickContainerSlot(client, syncId, backpackSlot, 0, ContainerInput.PICKUP);
        }
    }

    private int findInHotbar(Inventory inv, Predicate<ItemStack> matcher) {
        for (int i = 0; i < 9; i++) {
            if (matcher.test(inv.getItem(i))) return i;
        }
        return -1;
    }

    private int findInBackpack(Inventory inv, Predicate<ItemStack> matcher) {
        for (int i = 9; i < 36; i++) {
            if (matcher.test(inv.getItem(i))) return i;
        }
        return -1;
    }

    private boolean hasAnyItem(LocalPlayer player, Predicate<ItemStack> matcher) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < 36; i++) {
            if (matcher.test(inv.getItem(i))) return true;
        }
        return matcher.test(player.getOffhandItem());
    }

    private boolean hasAnyEmergencyFood(LocalPlayer player) {
        return hasAnyItem(player, s -> s.has(DataComponents.FOOD));
    }

    private static class LowDurabilityInfo {
        final String name;
        final int percent;

        LowDurabilityInfo(String name, int percent) {
            this.name = name;
            this.percent = percent;
        }
    }

    private LowDurabilityInfo findLowestDurabilityGear(LocalPlayer player, int thresholdPercent) {
        EquipmentSlot[] slotsToCheck = new EquipmentSlot[]{
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET,
                EquipmentSlot.MAINHAND,
                EquipmentSlot.OFFHAND
        };

        LowDurabilityInfo lowest = null;
        for (EquipmentSlot slot : slotsToCheck) {
            ItemStack stack = player.getItemBySlot(slot);
            if (!stack.isEmpty() && stack.isDamageableItem()) {
                int max = stack.getMaxDamage();
                if (max > 0) {
                    int remaining = max - stack.getDamageValue();
                    int pct = (int) Math.floor((remaining * 100.0) / max);
                    if (pct <= thresholdPercent) {
                        if (lowest == null || pct < lowest.percent) {
                            lowest = new LowDurabilityInfo(stack.getHoverName().getString(), Math.max(0, pct));
                        }
                    }
                }
            }
        }
        return lowest;
    }

    private boolean areAllEquipmentsAbovePercent(LocalPlayer player, int healthyPercent) {
        EquipmentSlot[] slotsToCheck = new EquipmentSlot[]{
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET,
                EquipmentSlot.MAINHAND,
                EquipmentSlot.OFFHAND
        };

        for (EquipmentSlot slot : slotsToCheck) {
            ItemStack stack = player.getItemBySlot(slot);
            if (!stack.isEmpty() && stack.isDamageableItem()) {
                int max = stack.getMaxDamage();
                if (max > 0) {
                    int remaining = max - stack.getDamageValue();
                    int pct = (int) Math.floor((remaining * 100.0) / max);
                    if (pct < healthyPercent) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    // =========================================================================
    //  Mode 2 专用：清除绑定在玩家身上的烟花推进效果
    // =========================================================================

    private void clearAttachedFireworkBoost(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.level == null) return;

        AABB searchBox = player.getBoundingBox().inflate(8.0);
        for (FireworkRocketEntity rocket : client.level.getEntitiesOfClass(FireworkRocketEntity.class, searchBox)) {
            if (isFireworkAttachedToPlayer(rocket, player)) {
                try {
                    if (cachedFireworkLifeField != null) {
                        int maxLife = (cachedFireworkLifetimeField != null) ? cachedFireworkLifetimeField.getInt(rocket) : 100;
                        cachedFireworkLifeField.setInt(rocket, Math.max(maxLife + 5, 200));
                    }
                } catch (Exception ignored) {}
                rocket.discard();
            }
        }
    }

    private boolean isFireworkAttachedToPlayer(FireworkRocketEntity rocket, LocalPlayer player) {
        try {
            if (cachedFireworkAttachedField == null) {
                for (Field f : FireworkRocketEntity.class.getDeclaredFields()) {
                    if (LivingEntity.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        cachedFireworkAttachedField = f;
                    } else if (f.getType() == int.class) {
                        f.setAccessible(true);
                        if (cachedFireworkLifeField == null) {
                            cachedFireworkLifeField = f;
                        } else if (cachedFireworkLifetimeField == null) {
                            cachedFireworkLifetimeField = f;
                        }
                    }
                }
            }
            if (cachedFireworkAttachedField != null) {
                Object attached = cachedFireworkAttachedField.get(rocket);
                if (attached == player) {
                    return true;
                }
            }
        } catch (Exception ignored) {}

        return player.isFallFlying() && rocket.distanceToSqr(player) <= 6.25;
    }

    // =========================================================================
    //  容器点击、落地自动胸甲
    // =========================================================================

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

        sendOverlay(player, Component.literal("§b[自动护甲] §a落地已自动换回胸甲"));
    }

    private boolean isActiveElytraPreset() {
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        if (cfg.enabled1 && isPresetElytraMode(cfg.name1)) return true;
        if (cfg.enabled2 && isPresetElytraMode(cfg.name2)) return true;
        if (cfg.enabled3 && isPresetElytraMode(cfg.name3)) return true;
        if (cfg.enabled4 && isPresetElytraMode(cfg.name4)) return true;
        return false;
    }

    private boolean isPresetElytraMode(String presetName) {
        if (presetName == null) return false;
        String lower = presetName.toLowerCase();
        return lower.contains("elytra") || lower.contains("鞘翅") || lower.contains("护甲");
    }

    private boolean isChestplateItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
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
        if (slot < 0 || slot >= 9 || client.player == null) return;
        SlotSwapper.swapWithHotbar(slot);
        if (client.player.getInventory().getSelectedSlot() != slot) {
            client.player.getInventory().setSelectedSlot(slot);
            if (client.getConnection() != null) {
                client.getConnection().send(new ServerboundSetCarriedItemPacket(slot));
            }
        }
    }

    private void checkTridentReleaseState(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return;

        if (riptideBoostWindowTicks > 0) {
            riptideBoostWindowTicks--;
            if (player.onGround() && riptideBoostWindowTicks < 50) {
                riptideBoostWindowTicks = 0;
            }
        }

        if (!AttributeSwapConfig.INSTANCE.enabled4 || !client.mouseHandler.isMouseGrabbed()) {
            wasHoldingTridentUse = false;
            tridentHoldTicks = 0;
            return;
        }

        boolean holdingTrident = player.getMainHandItem().is(Items.TRIDENT) || player.getOffhandItem().is(Items.TRIDENT);
        boolean useDown = client.options.keyUse.isDown();
        if (holdingTrident && useDown) {
            wasHoldingTridentUse = true;
            tridentHoldTicks++;
        } else {
            if (wasHoldingTridentUse && tridentHoldTicks >= 4) {
                riptideBoostWindowTicks = 60;
            }
            wasHoldingTridentUse = false;
            tridentHoldTicks = 0;
        }
    }

    private void checkBowReleaseTrigger(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return;
        if (!AttributeSwapConfig.INSTANCE.enabled5 || !client.mouseHandler.isMouseGrabbed()) {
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
        pendingTntBlockHit = blockHit;
        pendingTntFromBow = fromBow;

        syncSlotToServer(client, railSlot);
        client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, blockHit);

        tntCartStage = 1;
        tntStageTimer = 1;
    }

    private void tickTntCartSequence(Minecraft client) {
        if (tntCartStage == 0) return;
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null || pendingTntBlockHit == null) {
            resetTntCartState();
            return;
        }

        if (tntStageTimer > 0) {
            tntStageTimer--;
            return;
        }

        if (tntCartStage == 1) {
            int cartSlot = findTntMinecartSlot(player);
            if (cartSlot >= 0) {
                syncSlotToServer(client, cartSlot);
                BlockPos railPos = pendingTntBlockHit.getBlockPos().relative(pendingTntBlockHit.getDirection());
                BlockHitResult railCenterHit = new BlockHitResult(
                        Vec3.atCenterOf(railPos),
                        Direction.UP,
                        railPos,
                        false
                );
                client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, railCenterHit);
            }
            tntCartStage = pendingTntFromBow ? 3 : 2;
            tntStageTimer = 1;
        } else if (tntCartStage == 2) {
            int igniterSlot = findIgniterSlot(player);
            if (igniterSlot >= 0 && client.hitResult instanceof BlockHitResult blockHit && client.hitResult.getType() == HitResult.Type.BLOCK) {
                syncSlotToServer(client, igniterSlot);
                client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, blockHit);
            }
            tntCartStage = 3;
            tntStageTimer = 1;
        } else if (tntCartStage == 3) {
            if (tntOriginalSlot >= 0) {
                syncSlotToServer(client, tntOriginalSlot);
            }
            resetTntCartState();
        }
    }

    private void resetTntCartState() {
        tntCartStage = 0;
        tntStageTimer = 0;
        tntOriginalSlot = -1;
        pendingTntBlockHit = null;
        pendingTntFromBow = false;
    }

    private int findRailSlot(Player player) {
        int configured = AttributeSwapConfig.INSTANCE.railSlot5;
        if (configured >= 1 && configured <= 9 && isRailItem(player.getInventory().getItem(configured - 1))) {
            return configured - 1;
        }
        for (int i = 0; i < 9; i++) {
            if (isRailItem(player.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    private int findTntMinecartSlot(Player player) {
        int configured = AttributeSwapConfig.INSTANCE.tntCartSlot5;
        if (configured >= 1 && configured <= 9 && player.getInventory().getItem(configured - 1).is(Items.TNT_MINECART)) {
            return configured - 1;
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
        if (supplyMode != 0) return;
        Player player = client.player;
        if (player == null) return;
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        int slotA = -1, slotB = -1;
        if (cfg.enabled1) { slotA = cfg.primarySlot1 - 1; slotB = cfg.secondarySlot1 - 1; }
        else if (cfg.enabled2) { slotA = cfg.primarySlot2 - 1; slotB = cfg.secondarySlot2 - 1; }
        else if (cfg.enabled3) { slotA = cfg.primarySlot3 - 1; slotB = cfg.secondarySlot3 - 1; }
        else if (cfg.enabled4) { slotA = cfg.primarySlot4 - 1; slotB = cfg.secondarySlot4 - 1; }
        if (slotA < 0 || slotA >= 9) return;

        int currentSlot = player.getInventory().getSelectedSlot();
        ItemStack currentItem = player.getMainHandItem();
        ItemStack stackA = player.getInventory().getItem(slotA);
        ItemStack stackB = (slotB >= 0 && slotB < 9) ? player.getInventory().getItem(slotB) : ItemStack.EMPTY;

        // Mode 1: Spear Dashing / Spear Mace
        if (cfg.enabled1) {
            if (currentItem.is(Items.MACE)) {
                if (stackB.is(Items.WIND_CHARGE) && currentSlot != slotB) {
                    syncSlotToServer(client, slotB);
                    return;
                }
                if (stackA.is(Items.WIND_CHARGE) && currentSlot != slotA) {
                    syncSlotToServer(client, slotA);
                    return;
                }
                if (isSpearItem(stackA) && currentSlot != slotA && player.onGround()) {
                    syncSlotToServer(client, slotB >= 0 && stackB.is(Items.WIND_CHARGE) ? slotB : slotA);
                    return;
                }
                return;
            }

            if (isSpearItem(stackA) || isSpearItem(stackB)) {
                int spearSlot = isSpearItem(stackA) ? slotA : slotB;
                int followUpSlot = (spearSlot == slotA) ? slotB : slotA;
                syncSlotToServer(client, spearSlot);
                if (followUpSlot >= 0 && followUpSlot < 9 && followUpSlot != spearSlot) {
                    attackSlot = spearSlot;
                    returnSlot = followUpSlot;
                    finalRestoreSlot = currentSlot;
                    stageTimer = Math.max(1, cfg.attackDelayTicks);
                    comboStage = 3;
                }
                return;
            }
        }

        // Mode 3: Breach Sword Mace
        if (cfg.enabled3) {
            int swordSlot = isSwordOrAxe(stackA) ? slotA : (isSwordOrAxe(stackB) ? slotB : findSwordOrAxeSlot(player));
            int maceSlot = findPreferredMaceSlot(player, "breach");
            if (maceSlot < 0 || swordSlot < 0) return;

            int restoreWeaponSlot = (currentSlot == swordSlot || isSwordOrAxe(currentItem)) ? currentSlot : swordSlot;

            while (client.options.keyAttack.consumeClick()) {}

            syncSlotToServer(client, maceSlot);
            performRealAttack(client);

            attackSlot = maceSlot;
            returnSlot = restoreWeaponSlot;
            stageTimer = Math.max(1, cfg.postAttackHoldTicks);
            comboStage = 2;
            return;
        }

        // Mode 4: Trident Mace
        if (cfg.enabled4) {
            int tridentSlot = stackA.is(Items.TRIDENT) ? slotA : (stackB.is(Items.TRIDENT) ? slotB : findTridentSlot(player));
            int maceSlot = findPreferredMaceSlot(player, "density");
            if (maceSlot < 0) return;

            if (currentItem.is(Items.TRIDENT) && (riptideBoostWindowTicks > 0 || !player.onGround())) {
                riptideBoostWindowTicks = 0;
                syncSlotToServer(client, maceSlot);
                attackSlot = maceSlot;
                returnSlot = (tridentSlot >= 0) ? tridentSlot : currentSlot;
                stageTimer = Math.max(1, cfg.postAttackHoldTicks);
                comboStage = 2;
                return;
            }

            if (tridentSlot >= 0 && tridentSlot != maceSlot) {
                syncSlotToServer(client, maceSlot);
                attackSlot = maceSlot;
                returnSlot = tridentSlot;
                stageTimer = Math.max(1, cfg.postAttackHoldTicks);
                comboStage = 2;
                return;
            }
        }

        // Mode 2: Elytra Mace
        if (cfg.enabled2) {
            if (client.hitResult != null && client.hitResult.getType() == HitResult.Type.ENTITY) {
                clearAttachedFireworkBoost(client);
            }

            if (currentItem.is(Items.MACE)) {
                return;
            }

            int densityMace = findPreferredMaceSlot(player, "density");
            int targetMaceSlot = (densityMace >= 0) ? densityMace : (stackB.is(Items.MACE) ? slotB : slotA);
            int targetReturnSlot = (currentSlot != targetMaceSlot) ? currentSlot : ((slotB >= 0 && slotB < 9) ? slotB : slotA);

            syncSlotToServer(client, targetMaceSlot);
            attackSlot = targetMaceSlot;
            returnSlot = targetReturnSlot;
            stageTimer = Math.max(1, cfg.postAttackHoldTicks);
            comboStage = 2;
        }
    }

    private boolean isSpearItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id != null) {
            String path = id.getPath().toLowerCase();
            if (path.contains("spear") || path.contains("lance") || path.contains("pike")) {
                return true;
            }
        }
        String displayName = stack.getHoverName().getString().toLowerCase();
        return displayName.contains("spear") || displayName.contains("长矛") || displayName.contains("矛");
    }

    private int findWindChargeSlot(Player player) {
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(Items.WIND_CHARGE)) return i;
        }
        return -1;
    }

    private int findTridentSlot(Player player) {
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(Items.TRIDENT)) return i;
        }
        return -1;
    }

    private int findPreferredMaceSlot(Player player, String preferredEnchant) {
        int fallback = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.is(Items.MACE)) {
                if (getEnchantmentLevel(s, preferredEnchant) > 0) {
                    return i;
                }
                if (fallback < 0) fallback = i;
            }
        }
        return fallback;
    }

    private int findSwordOrAxeSlot(Player player) {
        for (int i = 0; i < 9; i++) {
            if (isSwordOrAxe(player.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    private void performRealAttack(Minecraft client) {
        if (client.player == null || client.gameMode == null) return;
        HitResult hit = client.hitResult;
        if (hit != null && hit.getType() == HitResult.Type.ENTITY && hit instanceof EntityHitResult entityHit) {
            if (AttributeSwapConfig.INSTANCE.enabled2) {
                clearAttachedFireworkBoost(client);
            }
            client.gameMode.attack(client.player, entityHit.getEntity());
        }
        client.player.resetAttackStrengthTicker();
    }

    private void resetCombo() {
        comboStage = 0;
        stageTimer = 0;
        attackSlot = -1;
        returnSlot = -1;
        finalRestoreSlot = -1;
    }

    private void onPresetToggled(Minecraft client, String presetName, boolean enabled, boolean exclusiveGroup,
                                 boolean swappedOrRestored, boolean closedMode5) {
        if (exclusiveGroup) resetCombo();
        AttributeSwapConfig.save();
        sendEnabledState();
        if (client.player != null) {
            String displayName = (presetName == null || presetName.isBlank()) ? "未命名预设" : presetName;
            String suffix = closedMode5 ? "（已自动关闭TNT矿车并恢复当前默认配装）" : "";
            String equipTip = "";
            if (swappedOrRestored) {
                equipTip = enabled ? " §e[已同步配装]" : " §b[已恢复默认配装]";
            }
            sendOverlay(client.player,
                    Component.literal("§6[" + displayName + "] §f" + (enabled ? "§a已开启" + suffix + equipTip : "§c已关闭" + equipTip))
            );
        }
    }

    public static void syncKeyMappingsFromConfig() {
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        if (toggleKey1 != null) toggleKey1.setKey(InputConstants.Type.KEYBOARD.getOrCreate(cfg.key1));
        if (toggleKey2 != null) toggleKey2.setKey(InputConstants.Type.KEYBOARD.getOrCreate(cfg.key2));
        if (toggleKey3 != null) toggleKey3.setKey(InputConstants.Type.KEYBOARD.getOrCreate(cfg.key3));
        if (toggleKey4 != null) toggleKey4.setKey(InputConstants.Type.KEYBOARD.getOrCreate(cfg.key4));
        if (toggleKey5 != null) toggleKey5.setKey(InputConstants.Type.KEYBOARD.getOrCreate(cfg.key5));
        if (loadoutSwitchKey != null) loadoutSwitchKey.setKey(InputConstants.Type.KEYBOARD.getOrCreate(cfg.loadoutSwitchKey));
        if (emergencySupplyKey != null) emergencySupplyKey.setKey(InputConstants.Type.KEYBOARD.getOrCreate(cfg.emergencyKey));
        KeyMapping.resetMapping();
    }

    public static void sendEnabledState() {
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean anyEnabled = cfg.enabled1 || cfg.enabled2 || cfg.enabled3 || cfg.enabled4 || cfg.enabled5;
        if (ClientPlayNetworking.canSend(AttributeSwapEnabledPayload.TYPE)) {
            ClientPlayNetworking.send(new AttributeSwapEnabledPayload(anyEnabled));
        }
    }
}
