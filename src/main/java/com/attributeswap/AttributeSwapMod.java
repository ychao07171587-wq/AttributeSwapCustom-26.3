package com.attributeswap;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;

import java.lang.reflect.Method;
import java.util.List;
import java.util.function.Predicate;

public class AttributeSwapMod implements ClientModInitializer {
    private static KeyMapping toggleKey1;
    private static KeyMapping toggleKey2;
    private static KeyMapping toggleKey3;
    private static KeyMapping toggleKey4;
    private static KeyMapping autoTntCartKey;
    private static KeyMapping emergencySupplyKey;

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

    private static int supplyMode = 0;
    private static int supplyOriginalHotbarSlot = -1;
    private static int supplyTargetHotbarSlot = -1;
    private static int supplySwappedBackpackSlot = -1;
    private static int alertCooldownTicks = 0;

    // 迷你头顶跟随血条 HUD 状态
    private static LivingEntity hudTrackedTarget = null;
    private static float displayedHealthRatio = 1.0f;
    private static float damageTrailRatio = 1.0f;
    private static int hudHoldTicks = 0;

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
                handleMode4Toggle(client);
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
                pearlDoubleClickTimer = 0;
                pendingWindChargeUse = false;
                wasHoldingBowUse = false;
                bowHoldTicks = 0;
                wasFallFlying = false;
                pendingChestplateRestoreOnLand = false;
                hudTrackedTarget = null;
                hudHoldTicks = 0;
                return;
            }

            updateHudTrackedTarget(client);
            tickEmergencyAlertAndSupply(client);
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

    // =========================================================================
    //  智能按需配装（以默认 PvP 配装为最高优先级，绝不盲目顶掉已有核心武器）
    //  默认配装: 1剑(0) 2烟花(1) 3鞘翅(2) 4矛(3) 5珍珠(4) 6金苹果(5) 7金胡萝卜(6) 8重锤(7) 9风弹(8)
    // =========================================================================

    private void handleCombatModeToggle(Minecraft client, int targetMode) {
        LocalPlayer player = client.player;
        if (player == null) return;

        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean wasActive = (targetMode == 1 && cfg.enabled1)
                || (targetMode == 2 && cfg.enabled2)
                || (targetMode == 3 && cfg.enabled3);
        boolean nextState = !wasActive;

        // Mode 1 / 2 / 3 互斥
        cfg.enabled1 = (targetMode == 1) && nextState;
        cfg.enabled2 = (targetMode == 2) && nextState;
        cfg.enabled3 = (targetMode == 3) && nextState;

        // 唯一冲突规则：Mode 4 可以和 Mode 1 & 3 共存；但只要开启 Mode 2，Mode 4 必须关闭！
        boolean closedMode4 = false;
        if (nextState && targetMode == 2 && cfg.enabled4) {
            cfg.enabled4 = false;
            closedMode4 = true;
        }

        // 先按最高优先级把所有不受当前活跃模式占用的格子还原为默认 PvP 配装
        // （如果 Mode 4 刚被关掉，这里会自动把 3号格鞘翅、6号格金苹果、7号格金胡萝卜退回快捷栏）
        boolean changed = syncHotbarToDefaultAndActiveModes(client);

        if (nextState && !isPresetElytraMode(getPresetName(targetMode))) {
            pendingChestplateRestoreOnLand = true;
        }

        onPresetToggled(client, getPresetName(targetMode), nextState, true, changed, closedMode4);
    }

    private void handleMode4Toggle(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return;

        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean nextState = !cfg.enabled4;
        cfg.enabled4 = nextState;

        // 如果开着 Mode 2 时强行开启 Mode 4，则关闭 Mode 2
        if (nextState && cfg.enabled2) {
            cfg.enabled2 = false;
        }

        boolean changed = syncHotbarToDefaultAndActiveModes(client);
        if (nextState) {
            pendingChestplateRestoreOnLand = true;
        }

        onPresetToggled(client, cfg.name4, nextState, false, changed, false);
    }

    /**
     * 核心配装同步器：
     * 1. 默认配装拥有最高优先级（1剑、2烟花、3鞘翅、4矛、5珍珠、6金苹果、7金胡萝卜、8重锤、9风弹）。
     * 2. 每个模式只检查自己真正需要的核心物品是否已在快捷栏中：
     *    - 已在快捷栏目标位置（或已在快捷栏任一格）时绝不乱换；
     *    - Mode 4 开启时，把 3号格(鞘翅)->弓，6号格(金苹果)->铁轨，7号格(金胡萝卜)->TNT矿车；
     *    - Mode 4 关闭（含开启 Mode 2 导致关闭）时，立刻把 3号格鞘翅、6号格金苹果、7号格金胡萝卜退回原位。
     */
    private boolean syncHotbarToDefaultAndActiveModes(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null || !client.mouseHandler.isMouseGrabbed()) return false;

        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean changed = false;

        // 决定 0~8 每个快捷栏位当前应该放什么（默认以默认 PvP 配装为最高优先级）
        // 默认: 0:剑, 1:烟花, 2:鞘翅, 3:矛, 4:珍珠, 5:金苹果, 6:金胡萝卜, 7:重锤, 8:风弹
        boolean mode4Active = cfg.enabled4;

        // 1. 先处理 3号格(index 2)、6号格(index 5)、7号格(index 6) —— 这是 Mode 4 与默认配装的唯一变动区
        int bowSlot = (cfg.bowSlot4 >= 1 && cfg.bowSlot4 <= 9) ? (cfg.bowSlot4 - 1) : 2;       // 默认第3格(index 2)
        int railSlot = (cfg.railSlot4 >= 1 && cfg.railSlot4 <= 9) ? (cfg.railSlot4 - 1) : 5;    // 默认第6格(index 5)
        int cartSlot = (cfg.tntCartSlot4 >= 1 && cfg.tntCartSlot4 <= 9) ? (cfg.tntCartSlot4 - 1) : 6; // 默认第7格(index 6)

        if (mode4Active) {
            changed |= ensureItemInSlotFromBackpack(client, bowSlot, s -> s.is(Items.BOW));
            changed |= ensureItemInSlotFromBackpack(client, railSlot, this::isRailItem);
            changed |= ensureItemInSlotFromBackpack(client, cartSlot, s -> s.is(Items.TNT_MINECART));
        } else {
            // Mode 4 未开启（或开启 Mode 2 把 Mode 4 关掉了）：把这三格恢复为 默认配装（鞘翅、金苹果、金胡萝卜）
            changed |= restoreDefaultSlotIfNotOccupied(client, 2, Items.ELYTRA);
            changed |= restoreDefaultSlotIfNotOccupied(client, 5, Items.GOLDEN_APPLE);
            changed |= restoreDefaultSlotIfNotOccupied(client, 6, Items.GOLDEN_CARROT);
        }

        // 2. 保护核心战斗武器：只有当默认位置缺少该武器时，才从背包补回，绝不把已在快捷栏的武器顶进背包
        changed |= restoreDefaultSlotIfNotOccupied(client, 0, Items.NETHERITE_SWORD); // 1格: 剑
        changed |= restoreDefaultSlotIfNotOccupied(client, 1, Items.FIREWORK_ROCKET); // 2格: 烟花
        changed |= restoreDefaultSlotIfNotOccupied(client, 3, Items.NETHERITE_SPEAR); // 4格: 矛
        changed |= restoreDefaultSlotIfNotOccupied(client, 4, Items.ENDER_PEARL);     // 5格: 珍珠
        changed |= restoreDefaultSlotIfNotOccupied(client, 7, Items.MACE);            // 8格: 重锤
        changed |= restoreDefaultSlotIfNotOccupied(client, 8, Items.WIND_CHARGE);     // 9格: 风弹

        // 3. 如果用户在配置里把 Mode 1/2/3 的主/副槽改到了非默认格，且快捷栏里目前没有该模式所需武器，才从背包补充
        if (cfg.enabled1) {
            changed |= ensureModeWeaponsAvailable(client, 1);
        } else if (cfg.enabled2) {
            changed |= ensureModeWeaponsAvailable(client, 2);
        } else if (cfg.enabled3) {
            changed |= ensureModeWeaponsAvailable(client, 3);
        }

        return changed;
    }

    /**
     * 若目标格当前不是 Mode 4 占用的格子，则检查它是否符合默认物品；
     * 若不在该格（例如被之前切乱顶进了背包），从背包找回并放回该默认格。
     */
    private boolean restoreDefaultSlotIfNotOccupied(Minecraft client, int defaultSlot, Item defaultItem) {
        LocalPlayer player = client.player;
        if (player == null) return false;
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;

        if (cfg.enabled4) {
            int bowSlot = (cfg.bowSlot4 >= 1 && cfg.bowSlot4 <= 9) ? (cfg.bowSlot4 - 1) : 2;
            int railSlot = (cfg.railSlot4 >= 1 && cfg.railSlot4 <= 9) ? (cfg.railSlot4 - 1) : 5;
            int cartSlot = (cfg.tntCartSlot4 >= 1 && cfg.tntCartSlot4 <= 9) ? (cfg.tntCartSlot4 - 1) : 6;
            if (defaultSlot == bowSlot || defaultSlot == railSlot || defaultSlot == cartSlot) {
                return false;
            }
        }

        Inventory inv = player.getInventory();
        ItemStack current = inv.getItem(defaultSlot);
        if (current.is(defaultItem)) {
            return false; // 已经在默认格里了，直接保留，绝不乱动
        }

        // 若该物品在快捷栏的其他格子里，不盲目打乱；只有它在背包(9~35)里时才把它换回默认格
        return ensureItemInSlotFromBackpack(client, defaultSlot, s -> s.is(defaultItem));
    }

    /**
     * 检查对应 Mode 所需的核心物品是否已经在快捷栏(0~8)里了：
     * 只要快捷栏里已经有了，就完全不动它（保护默认配装）；只有快捷栏完全没有时才从背包调入配置槽。
     */
    private boolean ensureModeWeaponsAvailable(Minecraft client, int modeIndex) {
        LocalPlayer player = client.player;
        if (player == null) return false;
        Inventory inv = player.getInventory();
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean changed = false;

        if (modeIndex == 1) {
            // Mode 1 需要: 矛 + 重锤
            if (findInHotbar(inv, this::isSpearItem) < 0) {
                int slotA = Mth.clamp(cfg.primarySlot1 - 1, 0, 8);
                changed |= ensureItemInSlotFromBackpack(client, slotA, this::isSpearItem);
            }
            if (findInHotbar(inv, s -> s.is(Items.MACE)) < 0) {
                int slotB = Mth.clamp(cfg.secondarySlot1 - 1, 0, 8);
                changed |= ensureItemInSlotFromBackpack(client, slotB, s -> s.is(Items.MACE));
            }
        } else if (modeIndex == 2) {
            // Mode 2 需要: 鞘翅 + 重锤
            if (findInHotbar(inv, s -> s.is(Items.ELYTRA)) < 0 && !player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) {
                int slotA = Mth.clamp(cfg.primarySlot2 - 1, 0, 8);
                changed |= ensureItemInSlotFromBackpack(client, slotA, s -> s.is(Items.ELYTRA));
            }
            if (findInHotbar(inv, s -> s.is(Items.MACE)) < 0) {
                int slotB = Mth.clamp(cfg.secondarySlot2 - 1, 0, 8);
                changed |= ensureItemInSlotFromBackpack(client, slotB, s -> s.is(Items.MACE));
            }
        } else if (modeIndex == 3) {
            // Mode 3 需要: 剑/斧 + 重锤
            if (findInHotbar(inv, this::isSwordOrAxe) < 0) {
                int slotA = Mth.clamp(cfg.primarySlot3 - 1, 0, 8);
                changed |= ensureItemInSlotFromBackpack(client, slotA, this::isSwordOrAxe);
            }
            if (findInHotbar(inv, s -> s.is(Items.MACE)) < 0) {
                int slotB = Mth.clamp(cfg.secondarySlot3 - 1, 0, 8);
                changed |= ensureItemInSlotFromBackpack(client, slotB, s -> s.is(Items.MACE));
            }
        }
        return changed;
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
            default -> "预设";
        };
    }

    // =========================================================================
    //  迷你头顶跟随血条 + 护甲细条 + 材质外发光边框 HUD（投影到目标头顶 3D 位置）
    // =========================================================================

    private void updateHudTrackedTarget(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.level == null) {
            hudTrackedTarget = null;
            return;
        }

        LivingEntity aimed = findBestTargetNearCrosshair(client, player, 24.0);
        if (aimed != null) {
            if (hudTrackedTarget != aimed) {
                hudTrackedTarget = aimed;
                float initRatio = Mth.clamp(aimed.getHealth() / Math.max(1.0f, aimed.getMaxHealth()), 0.0f, 1.0f);
                displayedHealthRatio = initRatio;
                damageTrailRatio = initRatio;
            }
            hudHoldTicks = 30;
        } else if (hudHoldTicks > 0) {
            hudHoldTicks--;
            if (hudHoldTicks == 0 || hudTrackedTarget == null || !hudTrackedTarget.isAlive() || hudTrackedTarget.isRemoved()) {
                hudTrackedTarget = null;
            }
        } else {
            hudTrackedTarget = null;
        }
    }

    private LivingEntity findBestTargetNearCrosshair(Minecraft client, LocalPlayer player, double maxDistance) {
        if (client.hitResult instanceof EntityHitResult directHit
                && directHit.getEntity() instanceof LivingEntity living
                && isValidHudTarget(player, living)) {
            return living;
        }

        Vec3 eyePos = player.getEyePosition(1.0f);
        Vec3 lookVec = player.getViewVector(1.0f).normalize();
        Vec3 endPos = eyePos.add(lookVec.scale(maxDistance));
        AABB searchBox = player.getBoundingBox().expandTowards(lookVec.scale(maxDistance)).inflate(2.5);

        EntityHitResult rayHit = ProjectileUtil.getEntityHitResult(
                player,
                eyePos,
                endPos,
                searchBox,
                e -> e instanceof LivingEntity living && isValidHudTarget(player, living),
                maxDistance * maxDistance
        );
        if (rayHit != null && rayHit.getEntity() instanceof LivingEntity living) {
            return living;
        }

        LivingEntity bestCandidate = null;
        double bestScore = Double.MAX_VALUE;
        List<Entity> nearby = client.level.getEntities(player, searchBox,
                e -> e instanceof LivingEntity living && isValidHudTarget(player, living));

        for (Entity entity : nearby) {
            LivingEntity living = (LivingEntity) entity;
            Vec3 targetCenter = living.getBoundingBox().getCenter();
            Vec3 toTarget = targetCenter.subtract(eyePos);
            double dist = toTarget.length();
            if (dist < 0.1 || dist > maxDistance) continue;

            double dot = lookVec.dot(toTarget.normalize());
            if (dot >= 0.866 && player.hasLineOfSight(living)) {
                double anglePenalty = (1.0 - dot) * 45.0;
                double score = anglePenalty + dist * 0.25;
                if (score < bestScore) {
                    bestScore = score;
                    bestCandidate = living;
                }
            }
        }
        return bestCandidate;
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
        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(true);

        double targetX = Mth.lerp(partialTick, target.xo, target.getX());
        double targetY = Mth.lerp(partialTick, target.yo, target.getY()) + target.getBbHeight() + 0.42;
        double targetZ = Mth.lerp(partialTick, target.zo, target.getZ());

        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();

        float[] projected = projectWorldToScreen(client, targetX, targetY, targetZ, screenWidth, screenHeight);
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

        // 迷你紧凑血条：基础 42x4 像素，随距离自适应缩放，不遮挡 PvP 准星
        float distScale = Mth.clamp(5.2f / Math.max(2.5f, distance), 0.72f, 1.12f);
        int barWidth = Math.max(32, Math.round(42 * distScale));
        int barHeight = Math.max(3, Math.round(4 * distScale));

        int barX = Math.round(screenX - barWidth / 2.0f);
        int barY = Math.round(screenY - barHeight - 4);

        barX = Mth.clamp(barX, 14, screenWidth - barWidth - 18);
        barY = Mth.clamp(barY, 8, screenHeight - 24);

        int armorValue = target.getArmorValue();
        boolean hasArmor = armorValue > 0 || hasAnyArmorEquipped(target);
        int glowBorderColor = getArmorMaterialGlowColor(target);

        if (hasArmor && glowBorderColor != 0) {
            int outerGlow = (glowBorderColor & 0x00FFFFFF) | 0x55000000;
            int innerGlow = (glowBorderColor & 0x00FFFFFF) | 0xDD000000;
            graphics.fill(barX - 2, barY - 2, barX + barWidth + 2, barY + barHeight + 2, outerGlow);
            graphics.fill(barX - 1, barY - 1, barX + barWidth + 1, barY + barHeight + 1, innerGlow);
        } else {
            graphics.fill(barX - 1, barY - 1, barX + barWidth + 1, barY + barHeight + 1, 0xCC101010);
        }

        graphics.fill(barX, barY, barX + barWidth, barY + barHeight, 0xCC181818);

        int trailWidth = Math.round(barWidth * Mth.clamp(damageTrailRatio, 0.0f, 1.0f));
        if (trailWidth > 0) {
            graphics.fill(barX, barY, barX + trailWidth, barY + barHeight, 0xDDFFFFFF);
        }

        int fillWidth = Math.round(barWidth * Mth.clamp(displayedHealthRatio, 0.0f, 1.0f));
        if (fillWidth > 0) {
            int mainColor;
            if (hasArmor) {
                mainColor = lerpRgbColor(0xFF9AA5B1, 0xFFE2E8F0, displayedHealthRatio);
            } else if (displayedHealthRatio > 0.5f) {
                mainColor = lerpRgbColor(0xFFE6C229, 0xFF39C848, (displayedHealthRatio - 0.5f) * 2.0f);
            } else {
                mainColor = lerpRgbColor(0xFFE03131, 0xFFE6C229, displayedHealthRatio * 2.0f);
            }
            graphics.fill(barX, barY, barX + fillWidth, barY + barHeight, mainColor);
            graphics.fill(barX, barY, barX + fillWidth, barY + 1, 0x55FFFFFF);
        }

        if (hasArmor) {
            int armorBarY = barY + barHeight + 1;
            int armorBarHeight = 2;
            float armorRatio = Mth.clamp(armorValue / 20.0f, 0.0f, 1.0f);
            int armorFill = Math.round(barWidth * armorRatio);
            graphics.fill(barX, armorBarY, barX + barWidth, armorBarY + armorBarHeight, 0xBB202428);
            if (armorFill > 0) {
                graphics.fill(barX, armorBarY, barX + armorFill, armorBarY + armorBarHeight, 0xFFE5ECF4);
            }
        }

        drawMiniHeart(graphics, barX - 7, barY, hasArmor);

        int displayHpInt = Math.max(1, Mth.ceil(curHealth));
        if (curHealth <= 0.0f) displayHpInt = 0;
        graphics.text(client.font, String.valueOf(displayHpInt), barX + barWidth + 3, barY - 2, 0xFFFFFFFF, true);
    }

    private static float[] projectWorldToScreen(Minecraft client, double worldX, double worldY, double worldZ,
                                                int screenWidth, int screenHeight) {
        Camera camera = client.gameRenderer.getMainCamera();
        Vec3 camPos = camera.position();

        double dx = worldX - camPos.x;
        double dy = worldY - camPos.y;
        double dz = worldZ - camPos.z;
        float distance = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);

        double fovDegrees = client.options.fov().get();
        if (client.player != null && client.player.isScoping()) {
            fovDegrees *= 0.1;
        }
        float fovRad = (float) Math.toRadians(fovDegrees);
        float aspect = (float) screenWidth / Math.max(1.0f, (float) screenHeight);

        Matrix4f projMatrix = new Matrix4f().perspective(fovRad, aspect, 0.05f, 1000.0f);
        Matrix4f viewMatrix = new Matrix4f().rotation(camera.rotation().conjugate(new Quaternionf()));

        Vector4f pos = new Vector4f((float) dx, (float) dy, (float) dz, 1.0f);
        viewMatrix.transform(pos);
        projMatrix.transform(pos);

        if (pos.w <= 0.001f) {
            return null;
        }

        float ndcX = pos.x / pos.w;
        float ndcY = pos.y / pos.w;

        float sx = (ndcX + 1.0f) * 0.5f * screenWidth;
        float sy = (1.0f - ndcY) * 0.5f * screenHeight;
        return new float[]{sx, sy, distance};
    }

    private static void drawMiniHeart(GuiGraphicsExtractor graphics, int x, int y, boolean silverTrim) {
        int border = silverTrim ? 0xFFD
