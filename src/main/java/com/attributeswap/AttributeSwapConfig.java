package com.attributeswap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.loader.api.FabricLoader;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;

public class AttributeSwapConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final File CONFIG_FILE = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("attributeswap.json")
            .toFile();

    public static AttributeSwapConfig INSTANCE = new AttributeSwapConfig();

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

    // Mode 1~4 主/副快捷栏槽位（1-9，默认对应：1=剑, 3=鞘翅, 4=长矛/三叉戟, 8=重锤）
    public int primarySlot1 = 4;
    public int secondarySlot1 = 8;

    public int primarySlot2 = 3;
    public int secondarySlot2 = 8;

    public int primarySlot3 = 1;
    public int secondarySlot3 = 8;

    public int primarySlot4 = 4;
    public int secondarySlot4 = 8;

    // Mode 5 瞬爆矿车槽位（1-9，默认：3=弓, 6=铁轨, 7=TNT矿车）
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
    }

    private static int clampSlot(int slot, int fallback) {
        return (slot >= 1 && slot <= 9) ? slot : fallback;
    }
}
