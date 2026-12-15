package com.attributeswap;

import com.mojang.blaze3d.platform.InputConstants;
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
                    .setTitle(Component.literal("AttributeSwap 自定义配置"));

            ConfigCategory general = builder.getOrCreateCategory(Component.literal("预设与热键设置"));
            ConfigCategory supply = builder.getOrCreateCategory(Component.literal("低耐久/残血预警与应急补给"));
            ConfigEntryBuilder eb = builder.entryBuilder();

            // ===== 预设 1 =====
            general.addEntry(eb.startStrField(Component.literal("【预设 1】自定义名称"), cfg.name1)
                    .setDefaultValue("预设 1")
                    .setSaveConsumer(val -> cfg.name1 = val)
                    .build());

            general.addEntry(eb.startBooleanToggle(Component.literal("【预设 1】开启状态"), cfg.enabled1)
                    .setDefaultValue(true)
                    .setSaveConsumer(val -> cfg.enabled1 = val)
                    .build());

            general.addEntry(eb.startKeyCodeField(
                            Component.literal("【预设 1】独立开关热键"),
                            InputConstants.Type.KEYBOARD.getOrCreate(cfg.key1))
                    .setDefaultValue(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_G))
                    .setKeySaveConsumer(key -> {
                        cfg.key1 = key.getValue();
                        AttributeSwapMod.syncKeyMappingsFromConfig();
                    })
                    .build());

            general.addEntry(eb.startIntSlider(Component.literal("【预设 1】主手栏位 (1-9)"), cfg.primarySlot1, 1, 9)
                    .setDefaultValue(1)
                    .setSaveConsumer(val -> cfg.primarySlot1 = val)
                    .build());

            general.addEntry(eb.startIntSlider(Component.literal("【预设 1】副切栏位 (1-9)"), cfg.secondarySlot1, 1, 9)
                    .setDefaultValue(2)
                    .setSaveConsumer(val -> cfg.secondarySlot1 = val)
                    .build());

            // ===== 预设 2 =====
            general.addEntry(eb.startStrField(Component.literal("【预设 2】自定义名称"), cfg.name2)
                    .setDefaultValue("预设 2")
                    .setSaveConsumer(val -> cfg.name2 = val)
                    .build());

            general.addEntry(eb.startBooleanToggle(Component.literal("【预设 2】开启状态"), cfg.enabled2)
                    .setDefaultValue(false)
                    .setSaveConsumer(val -> cfg.enabled2 = val)
                    .build());

            general.addEntry(eb.startKeyCodeField(
                            Component.literal("【预设 2】独立开关热键"),
                            InputConstants.Type.KEYBOARD.getOrCreate(cfg.key2))
                    .setDefaultValue(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_H))
                    .setKeySaveConsumer(key -> {
                        cfg.key2 = key.getValue();
                        AttributeSwapMod.syncKeyMappingsFromConfig();
                    })
                    .build());

            general.addEntry(eb.startIntSlider(Component.literal("【预设 2】主手栏位 (1-9)"), cfg.primarySlot2, 1, 9)
                    .setDefaultValue(1)
                    .setSaveConsumer(val -> cfg.primarySlot2 = val)
                    .build());

            general.addEntry(eb.startIntSlider(Component.literal("【预设 2】副切栏位 (1-9)"), cfg.secondarySlot2, 1, 9)
                    .setDefaultValue(3)
                    .setSaveConsumer(val -> cfg.secondarySlot2 = val)
                    .build());

            // ===== 预设 3 =====
            general.addEntry(eb.startStrField(Component.literal("【预设 3】自定义名称"), cfg.name3)
                    .setDefaultValue("预设 3")
                    .setSaveConsumer(val -> cfg.name3 = val)
                    .build());

            general.addEntry(eb.startBooleanToggle(Component.literal("【预设 3】开启状态"), cfg.enabled3)
                    .setDefaultValue(false)
                    .setSaveConsumer(val -> cfg.enabled3 = val)
                    .build());

            general.addEntry(eb.startKeyCodeField(
                            Component.literal("【预设 3】独立开关热键"),
                            InputConstants.Type.KEYBOARD.getOrCreate(cfg.key3))
                    .setDefaultValue(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_J))
                    .setKeySaveConsumer(key -> {
                        cfg.key3 = key.getValue();
                        AttributeSwapMod.syncKeyMappingsFromConfig();
                    })
                    .build());

            general.addEntry(eb.startIntSlider(Component.literal("【预设 3】主手栏位 (1-9)"), cfg.primarySlot3, 1, 9)
                    .setDefaultValue(1)
                    .setSaveConsumer(val -> cfg.primarySlot3 = val)
                    .build());

            general.addEntry(eb.startIntSlider(Component.literal("【预设 3】副切栏位 (1-9)"), cfg.secondarySlot3, 1, 9)
                    .setDefaultValue(4)
                    .setSaveConsumer(val -> cfg.secondarySlot3 = val)
                    .build());

            // ===== 预设 4（Mode 4 · 火焰弓瞬爆矿车）=====
            general.addEntry(eb.startStrField(Component.literal("【预设 4】自定义名称"), cfg.name4)
                    .setDefaultValue("Mode 4 火焰弓矿车")
                    .setSaveConsumer(val -> cfg.name4 = val)
                    .build());

            general.addEntry(eb.startBooleanToggle(Component.literal("【预设 4】开启状态"), cfg.enabled4)
                    .setDefaultValue(false)
                    .setSaveConsumer(val -> cfg.enabled4 = val)
                    .build());

            general.addEntry(eb.startKeyCodeField(
                            Component.literal("【预设 4】独立开关热键"),
                            InputConstants.Type.KEYBOARD.getOrCreate(cfg.key4))
                    .setDefaultValue(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_NUMPAD4))
                    .setKeySaveConsumer(key -> {
                        cfg.key4 = key.getValue();
                        AttributeSwapMod.syncKeyMappingsFromConfig();
                    })
                    .build());

            general.addEntry(eb.startIntSlider(Component.literal("【预设 4】火焰弓栏位 (0=不自动替换, 1-9)"), cfg.bowSlot4, 0, 9)
                    .setDefaultValue(3)
                    .setSaveConsumer(val -> cfg.bowSlot4 = val)
                    .build());

            general.addEntry(eb.startIntSlider(Component.literal("【预设 4】铁轨栏位 (0=仅自动查找, 1-9)"), cfg.railSlot4, 0, 9)
                    .setDefaultValue(6)
                    .setSaveConsumer(val -> cfg.railSlot4 = val)
                    .build());

            general.addEntry(eb.startIntSlider(Component.literal("【预设 4】TNT矿车栏位 (0=仅自动查找, 1-9)"), cfg.tntCartSlot4, 0, 9)
                    .setDefaultValue(7)
                    .setSaveConsumer(val -> cfg.tntCartSlot4 = val)
                    .build());

            // ===== 低耐久/残血预警与应急补给 =====
            supply.addEntry(eb.startBooleanToggle(Component.literal("开启低耐久/残血屏幕中央上方提醒"), cfg.emergencyAlertEnabled)
                    .setDefaultValue(true)
                    .setSaveConsumer(val -> cfg.emergencyAlertEnabled = val)
                    .build());

            supply.addEntry(eb.startKeyCodeField(
                            Component.literal("单击切换食物/经验瓶热键 (默认 Q)"),
                            InputConstants.Type.KEYBOARD.getOrCreate(cfg.emergencyKey))
                    .setDefaultValue(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_Q))
                    .setKeySaveConsumer(key -> {
                        cfg.emergencyKey = key.getValue();
                        AttributeSwapMod.syncKeyMappingsFromConfig();
                    })
                    .build());

            supply.addEntry(eb.startIntSlider(Component.literal("从背包调取补给品占用的快捷栏位 (0=当前手持格, 1-9)"), cfg.supplyHotbarSlot, 0, 9)
                    .setDefaultValue(9)
                    .setSaveConsumer(val -> cfg.supplyHotbarSlot = val)
                    .build());

            supply.addEntry(eb.startIntSlider(Component.literal("装备低耐久警报阈值 (默认 5%)"), cfg.lowDurabilityPercent, 1, 30)
                    .setDefaultValue(5)
                    .setSaveConsumer(val -> cfg.lowDurabilityPercent = val)
                    .build());

            supply.addEntry(eb.startIntSlider(Component.literal("经验瓶修装备健康恢复目标 (默认 65%，自动切回武器)"), cfg.healthyDurabilityPercent, 30, 95)
                    .setDefaultValue(65)
                    .setSaveConsumer(val -> cfg.healthyDurabilityPercent = val)
                    .build());

            supply.addEntry(eb.startFloatField(Component.literal("残血警报与最高优先切食物阈值 (颗心，默认 4.0)"), cfg.lowHealthHearts)
                    .setDefaultValue(4.0f)
                    .setMin(1.0f).setMax(10.0f)
                    .setSaveConsumer(val -> cfg.lowHealthHearts = val)
                    .build());

            builder.setSavingRunnable(() -> {
                AttributeSwapConfig.save();
                AttributeSwapMod.sendEnabledState();
            });

            return builder.build();
        };
    }
}
