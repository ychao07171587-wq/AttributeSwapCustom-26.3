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
    private static final File CONFIG_FILE = new File(
            FabricLoader.getInstance().getConfigDir().toFile(),
            "attributeswap.json"
    );

    public static AttributeSwapConfig INSTANCE = new AttributeSwapConfig();

    // 默认快捷键与开关
    public int key1 = InputConstants.KEY_G;
    public int key2 = InputConstants.KEY_H;
    public int key3 = InputConstants.KEY_J;
    public int key4 = InputConstants.KEY_K;

    public boolean enabled1 = false;
    public boolean enabled2 = false;
    public boolean enabled3 = false;
    public boolean enabled4 = false;

    public String name1 = "Spear Mace";
    public String name2 = "Elytra Mace";
    public String name3 = "Breach Sword Mace";
    public String name4 = "火焰弓瞬爆矿车";

    // 默认 PvP 配装槽位（1~9）
    // 1剑 2烟花 3鞘翅 4矛 5珍珠 6金苹果 7金胡萝卜 8重锤 9风弹
    public int primarySlot1 = 4;   // 矛
    public int secondarySlot1 = 8; // 重锤

    public int primarySlot2 = 3;   // 鞘翅
    public int secondarySlot2 = 8; // 重锤

    public int primarySlot3 = 1;   // 剑
    public int secondarySlot3 = 8; // 重锤

    // Mode 4 火焰弓瞬爆矿车槽位（1~9）
    public int bowSlot4 = 3;       // 弓
    public int railSlot4 = 6;      // 铁轨
    public int tntCartSlot4 = 7;   // TNT矿车

    // 攻击切换延迟与保持时长（tick）
    public int attackDelayTicks = 1;
    public int postAttackHoldTicks = 2;

    // 应急补给与低血量/低耐久预警
    public int emergencyKey = InputConstants.KEY_R;
    public boolean emergencyAlertEnabled = true;
    public float lowHealthHearts = 5.0f;
    public int lowDurabilityPercent = 20;
    public int healthyDurabilityPercent = 85;
    public int supplyHotbarSlot = 6;

    // 玩家与怪物/生物头顶血条独立显示距离（格）
    public double playerHealthBarRange = 24.0;
    public double mobHealthBarRange = 12.0;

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
        save();
    }

    public static void save() {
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
}
