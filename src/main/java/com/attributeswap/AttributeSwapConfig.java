package com.attributeswap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class AttributeSwapConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("attributeswap.json");

    public static AttributeSwapConfig INSTANCE = new AttributeSwapConfig();

    public boolean enabled1 = false;
    public int primarySlot1 = 1;
    public int secondarySlot1 = 2;

    public boolean enabled2 = false;
    public int primarySlot2 = 3;
    public int secondarySlot2 = 4;

    public boolean enabled3 = false;
    public int primarySlot3 = 5;
    public int secondarySlot3 = 6;

    public static void load() {
        if (Files.exists(CONFIG_PATH)) {
            try {
                String json = Files.readString(CONFIG_PATH);
                AttributeSwapConfig loaded = GSON.fromJson(json, AttributeSwapConfig.class);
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
            Files.createDirectories(CONFIG_PATH.getParent());
            Files.writeString(CONFIG_PATH, GSON.toJson(INSTANCE));
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void sanitize() {
        primarySlot1 = clampSlot(primarySlot1, 1);
        secondarySlot1 = clampSlot(secondarySlot1, 2);
        primarySlot2 = clampSlot(primarySlot2, 3);
        secondarySlot2 = clampSlot(secondarySlot2, 4);
        primarySlot3 = clampSlot(primarySlot3, 5);
        secondarySlot3 = clampSlot(secondarySlot3, 6);

        if (enabled1) {
            enabled2 = false;
            enabled3 = false;
        } else if (enabled2) {
            enabled3 = false;
        }
    }

    private static int clampSlot(int slot, int fallback) {
        return (slot >= 1 && slot <= 9) ? slot : fallback;
    }

    public boolean isAnyEnabled() {
        return enabled1 || enabled2 || enabled3;
    }

    public int getActivePrimarySlot() {
        if (enabled1) return primarySlot1;
        if (enabled2) return primarySlot2;
        if (enabled3) return primarySlot3;
        return primarySlot1;
    }

    public int getActiveSecondarySlot() {
        if (enabled1) return secondarySlot1;
        if (enabled2) return secondarySlot2;
        if (enabled3) return secondarySlot3;
        return secondarySlot1;
    }
}