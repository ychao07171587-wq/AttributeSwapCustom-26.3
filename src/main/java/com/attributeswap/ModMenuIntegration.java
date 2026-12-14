package com.attributeswap;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.network.chat.Component;

public class ModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return parent -> {
            AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;
            ConfigBuilder builder = ConfigBuilder.create()
                    .setParentScreen(parent)
                    .setTitle(Component.literal("AttributeSwap 配置"));

            ConfigCategory general = builder.getOrCreateCategory(Component.literal("通用设置"));
            ConfigEntryBuilder entryBuilder = builder.entryBuilder();

            general.addEntry(entryBuilder.startBooleanToggle(Component.literal("启用预设 1"), cfg.enabled1)
                    .setDefaultValue(true)
                    .setSaveConsumer(val -> cfg.enabled1 = val)
                    .build());

            general.addEntry(entryBuilder.startIntSlider(Component.literal("预设 1 - 主手栏位 (1-9)"), cfg.primarySlot1, 1, 9)
                    .setDefaultValue(1)
                    .setSaveConsumer(val -> cfg.primarySlot1 = val)
                    .build());

            general.addEntry(entryBuilder.startIntSlider(Component.literal("预设 1 - 副切栏位 (1-9)"), cfg.secondarySlot1, 1, 9)
                    .setDefaultValue(2)
                    .setSaveConsumer(val -> cfg.secondarySlot1 = val)
                    .build());

            general.addEntry(entryBuilder.startBooleanToggle(Component.literal("启用预设 2"), cfg.enabled2)
                    .setDefaultValue(false)
                    .setSaveConsumer(val -> cfg.enabled2 = val)
                    .build());

            general.addEntry(entryBuilder.startIntSlider(Component.literal("预设 2 - 主手栏位 (1-9)"), cfg.primarySlot2, 1, 9)
                    .setDefaultValue(1)
                    .setSaveConsumer(val -> cfg.primarySlot2 = val)
                    .build());

            general.addEntry(entryBuilder.startIntSlider(Component.literal("预设 2 - 副切栏位 (1-9)"), cfg.secondarySlot2, 1, 9)
                    .setDefaultValue(3)
                    .setSaveConsumer(val -> cfg.secondarySlot2 = val)
                    .build());

            general.addEntry(entryBuilder.startBooleanToggle(Component.literal("启用预设 3"), cfg.enabled3)
                    .setDefaultValue(false)
                    .setSaveConsumer(val -> cfg.enabled3 = val)
                    .build());

            general.addEntry(entryBuilder.startIntSlider(Component.literal("预设 3 - 主手栏位 (1-9)"), cfg.primarySlot3, 1, 9)
                    .setDefaultValue(1)
                    .setSaveConsumer(val -> cfg.primarySlot3 = val)
                    .build());

            general.addEntry(entryBuilder.startIntSlider(Component.literal("预设 3 - 副切栏位 (1-9)"), cfg.secondarySlot3, 1, 9)
                    .setDefaultValue(4)
                    .setSaveConsumer(val -> cfg.secondarySlot3 = val)
                    .build());

            builder.setSavingRunnable(() -> {
                AttributeSwapConfig.save();
                AttributeSwapMod.sendEnabledState();
            });

            return builder.build();
        };
    }
}
