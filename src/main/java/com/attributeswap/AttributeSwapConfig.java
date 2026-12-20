package com.attributeswap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.loader.api.FabricLoader;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.Arrays;

public class AttributeSwapConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final File CONFIG_FILE = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("attributeswap.json")
            .toFile();

    public static AttributeSwapConfig INSTANCE = new AttributeSwapConfig();

    // =========================================================================
    //  两套可自定义 PvP 默认配装枚举
    // =========================================================================
    public enum LoadoutItem {
        EMPTY("留空 / 不调整"),
        // 武器
        SWORD("剑 (Sword)"),
        AXE("斧头 (Axe)"),
        MACE("重锤 (任意 Mace)"),
        MACE_BREACH("破甲重锤 (Breach Mace)"),
        MACE_DENSITY("致密重锤 (Density Mace)"),
        SPEAR("长矛 (Spear)"),
        TRIDENT("三叉戟 (Trident)"),
        BOW("弓 (Bow)"),
        // 工具
        PICKAXE("镐子 (Pickaxe)"),
        // PvP 功能与生存道具
        SHIELD("盾牌 (Shield)"),
        COBWEB("蜘蛛网 (Cobweb)"),
        WATER_BUCKET("水桶 (Water Bucket)"),
        ELYTRA("鞘翅 (Elytra)"),
        FIREWORK("烟花火箭 (Firework)"),
        WIND_CHARGE("风弹 (Wind Charge)"),
        ENDER_PEARL("末影珍珠 (Ender Pearl)"),
        GOLDEN_APPLE("金苹果 (Golden Apple)"),
        ENCHANTED_GOLDEN_APPLE("附魔金苹果 (Notch Apple)"),
        GOLDEN_CARROT("金胡萝卜 (Golden Carrot)"),
        RAIL("铁轨 (Rail)"),
        TNT_MINECART("TNT 矿车 (TNT Minecart)");

        public final String displayName;

        LoadoutItem(String displayName) {
            this.displayName = displayName;
        }
    }

    // 当前选中的默认配装（1 = 配装1[前期无鞘翅], 2 = 配装2[后期有鞘翅]）
    public int activeLoadout = 2;
    public int loadoutSwitchKey = InputConstants.KEY_O;

    // 配装 1：前期 / 无鞘翅默认 9 格
    public String[] defaultLoadout1 = new String[]{
            LoadoutItem.SWORD.name(),          // 1
            LoadoutItem.AXE.name(),            // 2
            LoadoutItem.COBWEB.name(),         // 3
            LoadoutItem.WATER_BUCKET.name(),   // 4
            LoadoutItem.ENDER_PEARL.name(),    // 5
            LoadoutItem.GOLDEN_APPLE.name(),   // 6
            LoadoutItem.GOLDEN_CARROT.name(),  // 7
            LoadoutItem.PICKAXE.name(),        // 8
            LoadoutItem.SHIELD.name()          // 9
    };

    // 配装 2：后期 / 有鞘翅默认 9 格
    public String[] defaultLoadout2 = new String[]{
            LoadoutItem.SWORD.name(),          // 1
            LoadoutItem.FIREWORK.name(),       // 2
            LoadoutItem.COBWEB.name(),         // 3
            LoadoutItem.SPEAR.name(),          // 4
            LoadoutItem.ENDER_PEARL.name(),    // 5
            LoadoutItem.GOLDEN_APPLE.name(),   // 6
            LoadoutItem.GOLDEN_CARROT.name(),  // 7
            LoadoutItem.MACE_DENSITY.name(),   // 8
            LoadoutItem.WIND_CHARGE.name()     // 9
    };

    // 5 组预设开关（Mode 1~4 互斥，Mode 5 独立可叠加）
    public boolean enabled1 = false;
    public boolean enabled2 = false;
    public boolean enabled3 = false;
    public boolean enabled4 = false;
    public boolean enabled5 = false;

    // 5 组预设快捷键
    public int key1 = InputConstants.KEY_G; // Spear Mace
    public int key2 = InputConstants.KEY_H; // Elytra Mace
    public int key3 = InputConstants.KEY_J; // Breach Sword Mace
    public int key4 = InputConstants.KEY_K; // Trident Mace
    public int key5 = InputConstants.KEY_L; // Insta-Cart

    // 5 组预设名称
    public String name1 = "Spear Mace";
    public String name2 = "Elytra Mace";
    public String name3 = "Breach Sword Mace";
    public String name4 = "Trident Mace";
    public String name5 = "Insta-Cart";

    // Mode 1~4 主/副快捷栏槽位（1-9）
    public int primarySlot1 = 4;
    public int secondarySlot1 = 8;

    public int primarySlot2 = 3;
    public int secondarySlot2 = 8;

    public int primarySlot3 = 1;
    public int secondarySlot3 = 8;

    public int primarySlot4 = 4;
    public int secondarySlot4 = 8;

    // Mode 5 瞬爆矿车槽位（1-9）
    public int bowSlot5 = 3;
    public int railSlot5 = 6;
    public int tntCartSlot5 = 7;

    // 攻击切换延迟与停留帧数（Ticks）
    public int attackDelayTicks = 1;
    public int postAttackHoldTicks = 2;

    // 自定义头顶血条 HUD 独立显示距离（格）
    public double playerHealthBarRange = 20.0;
    public double mobHealthBarRange = 6.0;

    // 智能低耐久 / 残血预警 & 应急一键切补给配置
    public boolean emergencyAlertEnabled = true;
    public int emergencyKey = InputConstants.KEY_R;
    public float lowHealthHearts = 5.0f;
    public int lowDurabilityPercent = 20;
    public int healthyDurabilityPercent = 85;
    public int supplyHotbarSlot = 9;

    // 智能自动落地水 (Auto MLG) 配置
    public boolean autoMlgEnabled = true;
    public float autoMlgMinDamage = 4.0f; // 预计摔落扣血 >= 4 点 (2颗心) 时触发
    // 空中静止/无操作接管时间阈值（单位：tick，20 tick = 1 秒，默认 4 tick = 0.2 秒）
    public int autoMlgIdleOverrideTicks = 4;

    // 是否显示屏幕中央的提醒字幕（Overlay 提示）
    public boolean showOverlayMessages = true;

    public LoadoutItem getLoadoutItem(int loadoutIndex, int slotIndex) {
        String[] arr = (loadoutIndex == 1) ? defaultLoadout1 : defaultLoadout2;
        if (arr == null || slotIndex < 0 || slotIndex >= arr.length) return LoadoutItem.EMPTY;
        try {
            return LoadoutItem.valueOf(arr[slotIndex]);
        } catch (Exception e) {
            return LoadoutItem.EMPTY;
        }
    }

    public void setLoadoutItem(int loadoutIndex, int slotIndex, LoadoutItem item) {
        String[] arr = (loadoutIndex == 1) ? defaultLoadout1 : defaultLoadout2;
        if (arr != null && slotIndex >= 0 && slotIndex < arr.length) {
            arr[slotIndex] = (item != null ? item : LoadoutItem.EMPTY).name();
        }
    }

    public static void load() {
        if (CONFIG_FILE.exists()) {
            try (FileReader reader = new FileReader(CONFIG_FILE)) {
                AttributeSwapConfig loaded = GSON.fromJson(reader, AttributeSwapConfig.class);
                if (loaded != null) {
                    INSTANCE = loaded;
                }
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        INSTANCE.sanitize();
        save();
    }

    public static void save() {
        INSTANCE.sanitize();
        try {
            File parent = CONFIG_FILE.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            try (FileWriter writer = new FileWriter(CONFIG_FILE)) {
                GSON.toJson(INSTANCE, writer);
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sanitize() {
        if (activeLoadout != 1 && activeLoadout != 2) activeLoadout = 2;
        if (loadoutSwitchKey == 0) loadoutSwitchKey = InputConstants.KEY_O;

        defaultLoadout1 = ensureLoadoutArray(defaultLoadout1, new String[]{
                LoadoutItem.SWORD.name(), LoadoutItem.AXE.name(), LoadoutItem.COBWEB.name(),
                LoadoutItem.WATER_BUCKET.name(), LoadoutItem.ENDER_PEARL.name(), LoadoutItem.GOLDEN_APPLE.name(),
                LoadoutItem.GOLDEN_CARROT.name(), LoadoutItem.PICKAXE.name(), LoadoutItem.SHIELD.name()
        });
        defaultLoadout2 = ensureLoadoutArray(defaultLoadout2, new String[]{
                LoadoutItem.SWORD.name(), LoadoutItem.FIREWORK.name(), LoadoutItem.COBWEB.name(),
                LoadoutItem.SPEAR.name(), LoadoutItem.ENDER_PEARL.name(), LoadoutItem.GOLDEN_APPLE.name(),
                LoadoutItem.GOLDEN_CARROT.name(), LoadoutItem.MACE_DENSITY.name(), LoadoutItem.WIND_CHARGE.name()
        });

        if (name1 == null || name1.isBlank()) name1 = "Spear Mace";
        if (name2 == null || name2.isBlank()) name2 = "Elytra Mace";
        if (name3 == null || name3.isBlank()) name3 = "Breach Sword Mace";
        if (name4 == null || name4.isBlank()) name4 = "Trident Mace";
        if (name5 == null || name5.isBlank()) name5 = "Insta-Cart";

        if (key1 == 0) key1 = InputConstants.KEY_G;
        if (key2 == 0) key2 = InputConstants.KEY_H;
        if (key3 == 0) key3 = InputConstants.KEY_J;
        if (key4 == 0) key4 = InputConstants.KEY_K;
        if (key5 == 0) key5 = InputConstants.KEY_L;
        if (emergencyKey == 0) emergencyKey = InputConstants.KEY_R;

        primarySlot1 = clampSlot(primarySlot1, 4);
        secondarySlot1 = clampSlot(secondarySlot1, 8);
        primarySlot2 = clampSlot(primarySlot2, 3);
        secondarySlot2 = clampSlot(secondarySlot2, 8);
        primarySlot3 = clampSlot(primarySlot3, 1);
        secondarySlot3 = clampSlot(secondarySlot3, 8);
        primarySlot4 = clampSlot(primarySlot4, 4);
        secondarySlot4 = clampSlot(secondarySlot4, 8);

        bowSlot5 = clampSlot(bowSlot5, 3);
        railSlot5 = clampSlot(railSlot5, 6);
        tntCartSlot5 = clampSlot(tntCartSlot5, 7);

        if (attackDelayTicks < 0) attackDelayTicks = 1;
        if (postAttackHoldTicks < 1) postAttackHoldTicks = 2;

        if (playerHealthBarRange <= 0.5) playerHealthBarRange = 20.0;
        if (mobHealthBarRange <= 0.5) mobHealthBarRange = 6.0;

        if (lowHealthHearts <= 0.5f) lowHealthHearts = 5.0f;
        if (lowDurabilityPercent <= 0 || lowDurabilityPercent >= 100) lowDurabilityPercent = 20;
        if (healthyDurabilityPercent <= lowDurabilityPercent || healthyDurabilityPercent > 100) {
            healthyDurabilityPercent = 85;
        }
        supplyHotbarSlot = clampSlot(supplyHotbarSlot, 9);

        if (autoMlgMinDamage < 1.0f || autoMlgMinDamage > 40.0f) autoMlgMinDamage = 4.0f;
        if (autoMlgIdleOverrideTicks < 1 || autoMlgIdleOverrideTicks > 40) autoMlgIdleOverrideTicks = 4;
    }

    private static String[] ensureLoadoutArray(String[] arr, String[] fallback) {
        if (arr == null || arr.length != 9) {
            return Arrays.copyOf(fallback, 9);
        }
        for (int i = 0; i < 9; i++) {
            try {
                LoadoutItem.valueOf(arr[i]);
            } catch (Exception e) {
                arr[i] = fallback[i];
            }
        }
        return arr;
    }

    private static int clampSlot(int slot, int fallback) {
        return (slot >= 1 && slot <= 9) ? slot : fallback;
    }
}
