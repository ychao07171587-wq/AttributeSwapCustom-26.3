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

    public int attackDelayTicks = 2;
    public int postAttackHoldTicks = 3;

    // 预设 1
    public String name1 = "预设 1";
    public boolean enabled1 = true;
    public int key1 = InputConstants.KEY_G;
    public int primarySlot1 = 1;
    public int secondarySlot1 = 2;

    // 预设 2
    public String name2 = "预设 2";
    public boolean enabled2 = false;
    public int key2 = InputConstants.KEY_H;
    public int primarySlot2 = 1;
    public int secondarySlot2 = 3;

    // 预设 3
    public String name3 = "预设 3";
    public boolean enabled3 = false;
    public int key3 = InputConstants.KEY_J;
    public int primarySlot3 = 1;
    public int secondarySlot3 = 4;

    // 预设 4（Mode 4：火焰弓射箭自动瞬爆 TNT 矿车）
    public String name4 = "Mode 4 火焰弓矿车";
    public boolean enabled4 = false;
    public int key4 = InputConstants.KEY_NUMPAD4;
    // 0 表示仅搜索快捷栏不覆盖；1-9 表示开启 Mode 4 时自动从背包调入指定快捷栏位
    public int bowSlot4 = 3;
    public int railSlot4 = 6;
    public int tntCartSlot4 = 7;

    public static void load() {
        if (CONFIG_FILE.exists()) {
            try (FileReader reader = new FileReader(CONFIG_FILE)) {
                AttributeSwapConfig loaded = GSON.fromJson(reader, AttributeSwapConfig.class);
                if (loaded != null) {
                    INSTANCE = loaded;
                    if (INSTANCE.name4 == null || INSTANCE.name4.isBlank()) {
                        INSTANCE.name4 = "Mode 4 火焰弓矿车";
                    }
                    if (INSTANCE.key4 == 0) {
                        INSTANCE.key4 = InputConstants.KEY_NUMPAD4;
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        save();
    }

    public static void save() {
        try (FileWriter writer = new FileWriter(CONFIG_FILE)) {
            GSON.toJson(INSTANCE, writer);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
