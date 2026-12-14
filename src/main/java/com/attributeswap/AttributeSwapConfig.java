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

    // 模拟真人手动切武器的延迟参数（单位：Tick，1 Tick = 50毫秒）
    // 切到目标武器后，等待几个 Tick 再真正挥出左键攻击（推荐 1~2 Tick）
    public int attackDelayTicks = 2;
    // 攻击打出后，在目标武器上停留几个 Tick 再切到副切栏位（推荐 2~4 Tick，防止切太快丢失重锤判定）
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

    public static void load() {
        if (CONFIG_FILE.exists()) {
            try (FileReader reader = new FileReader(CONFIG_FILE)) {
                AttributeSwapConfig loaded = GSON.fromJson(reader, AttributeSwapConfig.class);
                if (loaded != null) {
                    INSTANCE = loaded;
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
