package com.attributeswap;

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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

    // 简易血条 HUD 渲染状态
    private static LivingEntity hudTrackedTarget = null;
    private static float displayedHealthRatio = 1.0f;
    private static float damageTrailRatio = 1.0f;
    private static int hudHoldTicks = 0;

    // 记录 Mode 1~4 开启时从背包置换到快捷栏的记录，关闭对应 Mode 时自动换回原本快捷栏物品
    private static final Map<Integer, List<SwapRecord>> modeSwapHistory = new HashMap<>();

    private record SwapRecord(int hotbarSlot, int backpackSlot) {}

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

        // 注册 MC 26.3 原生 Fabric HUD 元素（渲染在快捷栏之后，准星上方）
        HudElementRegistry.attachElementAfter(
                VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("attributeswap", "target_health_hud"),
                AttributeSwapMod::renderTargetHealthBarHud
        );

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            syncKeyMappingsFromConfig();
            sendEnabledState();
            resetEmergencySupplyState();
            modeSwapHistory.clear();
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
                handleExclusivePresetToggle(client, 1);
            }
            while (toggleKey2.consumeClick()) {
                handleExclusivePresetToggle(client, 2);
            }
            while (toggleKey3.consumeClick()) {
                handleExclusivePresetToggle(client, 3);
            }
            while (toggleKey4.consumeClick()) {
                boolean nextState = !cfg.enabled4;
                cfg.enabled4 = nextState;
                boolean swappedNow;
                if (nextState) {
                    swappedNow = autoEquipForInstaCart(client);
                    pendingChestplateRestoreOnLand = true;
                } else {
                    swappedNow = restoreSwappedItemsForMode(client, 4);
                }
                onPresetToggled(client, cfg.name4, cfg.enabled4, false, swappedNow);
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
                modeSwapHistory.clear();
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

    private void handleExclusivePresetToggle(Minecraft client, int targetPreset) {
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean was1 = cfg.enabled1;
        boolean was2 = cfg.enabled2;
        boolean was3 = cfg.enabled3;

        boolean nextState = (targetPreset == 1 && !was1)
                || (targetPreset == 2 && !was2)
                || (targetPreset == 3 && !was3);

        boolean restoredAny = false;
        if (was1) restoredAny |= restoreSwappedItemsForMode(client, 1);
        if (was2) restoredAny |= restoreSwappedItemsForMode(client, 2);
        if (was3) restoredAny |= restoreSwappedItemsForMode(client, 3);

        cfg.enabled1 = (targetPreset == 1) && nextState;
        cfg.enabled2 = (targetPreset == 2) && nextState;
        cfg.enabled3 = (targetPreset == 3) && nextState;

        boolean equipped = false;
        if (nextState) {
            equipped = autoEquipForCombatPreset(client, targetPreset);
            String targetName = getPresetName(targetPreset);
            if (!isPresetElytraMode(targetName)) {
                pendingChestplateRestoreOnLand = true;
            }
        }

        String name = getPresetName(targetPreset);
        onPresetToggled(client, name, nextState, true, nextState ? equipped : restoredAny);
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

    private boolean restoreSwappedItemsForMode(Minecraft client, int modeIndex) {
        List<SwapRecord> records = modeSwapHistory.remove(modeIndex);
        if (records == null || records.isEmpty()) return false;

        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null) return false;

        int syncId = player.inventoryMenu.containerId;
        for (int i = records.size() - 1; i >= 0; i--) {
            SwapRecord rec = records.get(i);
            int hotbarContainerSlot = 36 + rec.hotbarSlot;
            clickContainerSlot(client, syncId, rec.backpackSlot, 0, ContainerInput.PICKUP);
            clickContainerSlot(client, syncId, hotbarContainerSlot, 0, ContainerInput.PICKUP);
            if (!player.inventoryMenu.getCarried().isEmpty()) {
                clickContainerSlot(client, syncId, rec.backpackSlot, 0, ContainerInput.PICKUP);
            }
        }
        return true;
    }

    // =========================================================================
    //  简易动态血条 + 护甲银条 + 材质外发光边框 HUD（MC 26.3 GuiGraphicsExtractor）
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
            hudHoldTicks = 40;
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
            if (dot >= 0.848 && player.hasLineOfSight(living)) {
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
        float maxHealth = Math.max(1.0f, target.getMaxHealth());
        float curHealth = Mth.clamp(target.getHealth(), 0.0f, maxHealth);
        float actualRatio = curHealth / maxHealth;

        displayedHealthRatio = Mth.lerp(0.22f, displayedHealthRatio, actualRatio);
        if (damageTrailRatio < displayedHealthRatio) {
            damageTrailRatio = displayedHealthRatio;
        } else {
            damageTrailRatio = Mth.lerp(0.08f, damageTrailRatio, displayedHealthRatio);
        }

        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();

        int barWidth = 96;
        int barHeight = 9;
        int barX = (screenWidth - barWidth) / 2 + 4;
        int barY = screenHeight / 2 - 28;

        int armorValue = target.getArmorValue();
        boolean hasArmor = armorValue > 0 || hasAnyArmorEquipped(target);
        int glowBorderColor = getArmorMaterialGlowColor(target);

        if (hasArmor && glowBorderColor != 0) {
            int outerGlow = (glowBorderColor & 0x00FFFFFF) | 0x66000000;
            int innerGlow = (glowBorderColor & 0x00FFFFFF) | 0xEE000000;
            graphics.fill(barX - 3, barY - 3, barX + barWidth + 3, barY + barHeight + 3, outerGlow);
            graphics.fill(barX - 2, barY - 2, barX + barWidth + 2, barY + barHeight + 2, innerGlow);
        }

        graphics.fill(barX - 1, barY - 1, barX + barWidth + 1, barY + barHeight + 1, 0xFF101010);
        graphics.fill(barX, barY, barX + barWidth, barY + barHeight, 0xCC1E1E1E);

        int trailWidth = Math.round(barWidth * Mth.clamp(damageTrailRatio, 0.0f, 1.0f));
        if (trailWidth > 0) {
            graphics.fill(barX, barY, barX + trailWidth, barY + barHeight, 0xDDFFFFFF);
        }

        int fillWidth = Math.round(barWidth * Mth.clamp(displayedHealthRatio, 0.0f, 1.0f));
        if (fillWidth > 0) {
            int mainColor;
            int topHighlightColor;
            if (hasArmor) {
                mainColor = lerpRgbColor(0xFF9EA8B3, 0xFFDCE4EC, displayedHealthRatio);
                topHighlightColor = 0x55FFFFFF;
            } else {
                if (displayedHealthRatio > 0.5f) {
                    float t = (displayedHealthRatio - 0.5f) * 2.0f;
                    mainColor = lerpRgbColor(0xFFE6C229, 0xFF39C848, t);
                } else {
                    float t = displayedHealthRatio * 2.0f;
                    mainColor = lerpRgbColor(0xFFE03131, 0xFFE6C229, t);
                }
                topHighlightColor = 0x44FFFFFF;
            }
            graphics.fill(barX, barY, barX + fillWidth, barY + barHeight, mainColor);
            graphics.fill(barX, barY, barX + fillWidth, barY + 2, topHighlightColor);
        }

        if (hasArmor) {
            int armorBarY = barY + barHeight + 1;
            int armorBarHeight = 3;
            float armorRatio = Mth.clamp(armorValue / 20.0f, 0.0f, 1.0f);
            int armorFill = Math.round(barWidth * armorRatio);
            graphics.fill(barX - 1, armorBarY, barX + barWidth + 1, armorBarY + armorBarHeight + 1, 0xFF101010);
            graphics.fill(barX, armorBarY, barX + barWidth, armorBarY + armorBarHeight, 0xBB25282C);
            if (armorFill > 0) {
                graphics.fill(barX, armorBarY, barX + armorFill, armorBarY + armorBarHeight, 0xFFE5ECF4);
            }
        }

        int heartX = barX - 12;
        int heartY = barY + 1;
        drawPixelHeart(graphics, heartX, heartY, hasArmor);

        int displayHpInt = Math.max(1, Mth.ceil(curHealth));
        if (curHealth <= 0.0f) displayHpInt = 0;
        String hpText = String.valueOf(displayHpInt);
        graphics.text(client.font, hpText, barX + barWidth + 4, barY + 1, 0xFFFFFFFF, true);
    }

    private static void drawPixelHeart(GuiGraphicsExtractor graphics, int x, int y, boolean silverTrim) {
        int outline = silverTrim ? 0xFFD8E2EC : 0xFF141414;
        graphics.fill(x + 1, y, x + 3, y + 1, outline);
        graphics.fill(x + 4, y, x + 6, y + 1, outline);
        graphics.fill(x, y + 1, x + 7, y + 4, outline);
        graphics.fill(x + 1, y + 4, x + 6, y + 5, outline);
        graphics.fill(x + 2, y + 5, x + 5, y + 6, outline);
        graphics.fill(x + 3, y + 6, x + 4, y + 7, outline);

        graphics.fill(x + 1, y + 1, x + 3, y + 3, 0xFFE52525);
        graphics.fill(x + 4, y + 1, x + 6, y + 3, 0xFFE52525);
        graphics.fill(x + 1, y + 3, x + 6, y + 4, 0xFFC91A1A);
        graphics.fill(x + 2, y + 4, x + 5, y + 5, 0xFFC91A1A);
        graphics.fill(x + 3, y + 5, x + 4, y + 6, 0xFFA81212);
        graphics.fill(x + 1, y + 1, x + 2, y + 2, 0xFFFF8A8A);
    }

    private static boolean hasAnyArmorEquipped(LivingEntity entity) {
        return !entity.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                || !entity.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                || !entity.getItemBySlot(EquipmentSlot.LEGS).isEmpty()
                || !entity.getItemBySlot(EquipmentSlot.FEET).isEmpty();
    }

    private static int getArmorMaterialGlowColor(LivingEntity entity) {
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
                color = 0xFFB84DFF;
            } else if (path.startsWith("diamond_")) {
                rank = 5;
                color = 0xFF2CE6FF;
            } else if (path.startsWith("iron_")) {
                rank = 4;
                color = 0xFFE6EEF8;
            } else if (path.startsWith("golden_")) {
                rank = 3;
                color = 0xFFFFD43B;
            } else if (path.startsWith("chainmail_") || path.startsWith("copper_")) {
                rank = 2;
                color = 0xFF94A3B8;
            } else if (path.startsWith("leather_") || stack.is(Items.TURTLE_HELMET)) {
                rank = 1;
                color = 0xFFE08E45;
            }

            if (rank > bestRank) {
                bestRank = rank;
                bestColor = color;
            }
        }
        return bestColor;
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
            player.sendOverlayMessage(Component.literal(
                    String.format("§c§l⚠ 残血(%.1f心) + %s 仅剩 %d%%！§e单击 [%s] 优先切食物回血",
                            hearts, lowGear.name, lowGear.percent, keyName)
            ));
            alertCooldownTicks = 18;
        } else if (isLowHealth) {
            float hearts = player.getHealth() / 2.0f;
            player.sendOverlayMessage(Component.literal(
                    String.format("§c§l⚠ 生命值过低 (%.1f 颗心)！§e单击 [%s] 切换食物回血", hearts, keyName)
            ));
            alertCooldownTicks = 18;
        } else if (lowGear != null) {
            player.sendOverlayMessage(Component.literal(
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

        player.sendOverlayMessage(Component.literal("§7[应急补给] 当前状态健康或背包无可用补给品"));
    }

    private boolean activateSupplyItem(Minecraft client, int targetMode) {
        LocalPlayer player = client.player;
        if (player == null) return false;
        Inventory inv = player.getInventory();
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;

        int foundHotbarSlot = -1;
        int foundBackpackSlot = -1;

        if (targetMode == 1) {
            foundHotbarSlot = findInHotbar(inv, s -> s.is(Items.ENCHANTED_GOLDEN_APPLE) || s.is(Items.GOLDEN_APPLE));
            if (foundHotbarSlot < 0) {
                foundBackpackSlot = findInBackpack(inv, s -> s.is(Items.ENCHANTED_GOLDEN_APPLE) || s.is(Items.GOLDEN_APPLE));
            }
            if (foundHotbarSlot < 0 && foundBackpackSlot < 0) {
                foundHotbarSlot = findInHotbar(inv, s -> s.is(Items.GOLDEN_CARROT));
                if (foundHotbarSlot < 0) {
                    foundBackpackSlot = findInBackpack(inv, s -> s.is(Items.GOLDEN_CARROT));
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
            player.sendOverlayMessage(Component.literal("§a[应急补给] §f已直接切至快捷栏 " + (foundHotbarSlot + 1) + " 格: §e" + itemName));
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
        player.sendOverlayMessage(Component.literal("§a[应急补给] §f已从背包调取 §e" + itemName + " §f至第 " + (targetSlot + 1) + " 格（完成后自动归位）"));
        return true;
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
            player.sendOverlayMessage(Component.literal(tipMessage));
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
        return hasAnyItem(player, s ->
                s.is(Items.ENCHANTED_GOLDEN_APPLE) || s.is(Items.GOLDEN_APPLE) || s.is(Items.GOLDEN_CARROT)
        );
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
    //  原有容器点击、自动胸甲、连招切装（含开关自动还原）与瞬爆矿车逻辑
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

    private boolean autoEquipForCombatPreset(Minecraft client, int presetIndex) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null || !client.mouseHandler.isMouseGrabbed()) return false;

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

        boolean isElytraMode = isPresetElytraMode(presetName);
        boolean wantSpearInA = lowerName.contains("spear") || lowerName.contains("矛") || presetIndex == 1;
        boolean wantMaceInB = lowerName.contains("mace") || lowerName.contains("锤") || presetIndex == 1 || presetIndex == 2;
        boolean wantWindInB = lowerName.contains("wind") || lowerName.contains("风");

        if (isElytraMode) {
            if (forceSwapIntoHotbar(client, presetIndex, slotA, this::isElytraOrChestplate)) swappedAny = true;
        } else if (wantSpearInA) {
            if (forceSwapIntoHotbar(client, presetIndex, slotA, this::isSpearItem)) {
                swappedAny = true;
            } else if (forceSwapIntoHotbar(client, presetIndex, slotA, s -> s.is(Items.MACE))) {
                swappedAny = true;
            }
        } else {
            if (forceSwapIntoHotbar(client, presetIndex, slotA, s -> s.is(Items.MACE))) {
                swappedAny = true;
            } else if (forceSwapIntoHotbar(client, presetIndex, slotA, this::isSwordOrAxe)) {
                swappedAny = true;
            }
        }

        if (slotB >= 0 && slotB < 9 && slotB != slotA) {
            if (wantWindInB) {
                if (forceSwapIntoHotbar(client, presetIndex, slotB, s -> s.is(Items.WIND_CHARGE))) swappedAny = true;
            } else if (wantMaceInB) {
                if (forceSwapIntoHotbar(client, presetIndex, slotB, s -> s.is(Items.MACE))) {
                    swappedAny = true;
                } else if (forceSwapIntoHotbar(client, presetIndex, slotB, s -> s.is(Items.WIND_CHARGE))) {
                    swappedAny = true;
                }
            } else if (isElytraMode) {
                if (forceSwapIntoHotbar(client, presetIndex, slotB, s -> s.is(Items.MACE))) swappedAny = true;
            } else {
                if (forceSwapIntoHotbar(client, presetIndex, slotB, s -> s.is(Items.WIND_CHARGE))) {
                    swappedAny = true;
                } else if (forceSwapIntoHotbar(client, presetIndex, slotB, this::isSwordOrAxe)) {
                    swappedAny = true;
                }
            }
        }

        return swappedAny;
    }

    private boolean autoEquipForInstaCart(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null || !client.mouseHandler.isMouseGrabbed()) return false;

        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
        boolean swappedAny = false;

        if (cfg.bowSlot4 >= 1 && cfg.bowSlot4 <= 9) {
            if (forceSwapIntoHotbar(client, 4, cfg.bowSlot4 - 1, s -> s.is(Items.BOW))) {
                swappedAny = true;
            }
        }

        if (cfg.railSlot4 >= 1 && cfg.railSlot4 <= 9) {
            if (forceSwapIntoHotbar(client, 4, cfg.railSlot4 - 1, this::isRailItem)) {
                swappedAny = true;
            }
        }

        if (cfg.tntCartSlot4 >= 1 && cfg.tntCartSlot4 <= 9) {
            if (forceSwapIntoHotbar(client, 4, cfg.tntCartSlot4 - 1, s -> s.is(Items.TNT_MINECART))) {
                swappedAny = true;
            }
        }

        return swappedAny;
    }

    private boolean forceSwapIntoHotbar(Minecraft client, int modeIndex, int targetHotbarSlot, Predicate<ItemStack> matcher) {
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

        modeSwapHistory.computeIfAbsent(modeIndex, k -> new ArrayList<>())
                .add(new SwapRecord(targetHotbarSlot, backpackSlot));
        return true;
    }

    private boolean isChestplateItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id != null && id.getPath().endsWith("_chestplate");
    }

    private boolean isElytraOrChestplate(ItemStack stack) {
        return stack.is(Items.ELYTRA) || isChestplateItem(stack);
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
        if (configured >= 1 && configured <= 9 && isRailItem(player.getInventory().getItem(configured - 1))) {
            return configured - 1;
        }
        for (int i = 0; i < 9; i++) {
            if (isRailItem(player.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    private int findTntMinecartSlot(Player player) {
        int configured = AttributeSwapConfig.INSTANCE.tntCartSlot4;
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

    private void onPresetToggled(Minecraft client, String presetName, boolean enabled, boolean exclusiveGroup, boolean swappedOrRestored) {
        if (exclusiveGroup) resetCombo();
        AttributeSwapConfig.save();
        sendEnabledState();
        if (client.player != null) {
            String displayName = (presetName == null || presetName.isBlank()) ? "未命名预设" : presetName;
            String suffix = exclusiveGroup ? "（已自动关闭其他模式）" : "";
            String equipTip = "";
            if (swappedOrRestored) {
                equipTip = enabled ? " §e[已自动从背包配装]" : " §b[已自动还原原本快捷栏装备]";
            }
            client.player.sendOverlayMessage(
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
        if (emergencySupplyKey != null) emergencySupplyKey.setKey(InputConstants.Type.KEYBOARD.getOrCreate(cfg.emergencyKey));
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
