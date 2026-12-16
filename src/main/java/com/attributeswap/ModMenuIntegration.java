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
                    .setTitle(Component.literal("AttributeSwap 自定义设置"));

            builder.setSavingRunnable(() -> {
                AttributeSwapConfig.save();
                AttributeSwapMod.syncKeyMappingsFromConfig();
                AttributeSwapMod.sendEnabledState();
            });

            ConfigEntryBuilder entryBuilder = builder.entryBuilder();

            // 1. 战斗模式与延迟设置
            ConfigCategory combatCat = builder.getOrCreateCategory(Component.literal("战斗模式与延迟"));

            combatCat.addEntry(entryBuilder.startIntSlider(
                            Component.literal("攻击切换延迟 (Ticks)"), cfg.attackDelayTicks, 0, 10)
                    .setDefaultValue(1)
                    .setSaveConsumer(val -> cfg.attackDelayTicks = val)
                    .build());

            combatCat.addEntry(entryBuilder.startIntSlider(
                            Component.literal("重锤命中后保持 (Ticks)"), cfg.postAttackHoldTicks, 1, 10)
                    .setDefaultValue(2)
                    .setSaveConsumer(val -> cfg.postAttackHoldTicks = val)
                    .build());

            combatCat.addEntry(entryBuilder.startBooleanToggle(
                            Component.literal("Mode 1: " + cfg.name1), cfg.enabled1)
                    .setDefaultValue(false)
                    .setSaveConsumer(val -> cfg.enabled1 = val)
                    .build());

            combatCat.addEntry(entryBuilder.startIntSlider(
                            Component.literal("Mode 1 主武器格位 (1-9)"), cfg.primarySlot1, 1, 9)
                    .setDefaultValue(4)
                    .setSaveConsumer(val -> cfg.primarySlot1 = val)
                    .build());

            combatCat.addEntry(entryBuilder.startIntSlider(
                            Component.literal("Mode 1 副武器格位 (1-9)"), cfg.secondarySlot1, 1, 9)
                    .setDefaultValue(8)
                    .setSaveConsumer(val -> cfg.secondarySlot1 = val)
                    .build());

            combatCat.addEntry(entryBuilder.startBooleanToggle(
                            Component.literal("Mode 2: " + cfg.name2), cfg.enabled2)
                    .setDefaultValue(false)
                    .setSaveConsumer(val -> cfg.enabled2 = val)
                    .build());

            combatCat.addEntry(entryBuilder.startIntSlider(
                            Component.literal("Mode 2 鞘翅格位 (1-9)"), cfg.primarySlot2, 1, 9)
                    .setDefaultValue(3)
                    .setSaveConsumer(val -> cfg.primarySlot2 = val)
                    .build());

            combatCat.addEntry(entryBuilder.startIntSlider(
                            Component.literal("Mode 2 重锤格位 (1-9)"), cfg.secondarySlot2, 1, 9)
                    .setDefaultValue(8)
                    .setSaveConsumer(val -> cfg.secondarySlot2 = val)
                    .build());

            combatCat.addEntry(entryBuilder.startBooleanToggle(
                            Component.literal("Mode 3: " + cfg.name3), cfg.enabled3)
                    .setDefaultValue(false)
                    .setSaveConsumer(val -> cfg.enabled3 = val)
                    .build());

            combatCat.addEntry(entryBuilder.startIntSlider(
                            Component.literal("Mode 3 剑/斧格位 (1-9)"), cfg.primarySlot3, 1, 9)
                    .setDefaultValue(1)
                    .setSaveConsumer(val -> cfg.primarySlot3 = val)
                    .build());

            combatCat.addEntry(entryBuilder.startIntSlider(
                            Component.literal("Mode 3 重锤格位 (1-9)"), cfg.secondarySlot3, 1, 9)
                    .setDefaultValue(8)
                    .setSaveConsumer(val -> cfg.secondarySlot3 = val)
                    .build());

            combatCat.addEntry(entryBuilder.startBooleanToggle(
                            Component.literal("Mode 4: " + cfg.name4), cfg.enabled4)
                    .setDefaultValue(false)
                    .setSaveConsumer(val -> cfg.enabled4 = val)
                    .build());

            combatCat.addEntry(entryBuilder.startIntSlider(
                            Component.literal("Mode 4 弓格位 (1-9)"), cfg.bowSlot4, 1, 9)
                    .setDefaultValue(3)
                    .setSaveConsumer(val -> cfg.bowSlot4 = val)
                    .build());

            combatCat.addEntry(entryBuilder.startIntSlider(
                            Component.literal("Mode 4 铁轨格位 (1-9)"), cfg.railSlot4, 1, 9)
                    .setDefaultValue(6)
                    .setSaveConsumer(val -> cfg.railSlot4 = val)
                    .build());

            combatCat.addEntry(entryBuilder.startIntSlider(
                            Component.literal("Mode 4 TNT矿车格位 (1-9)"), cfg.tntCartSlot4, 1, 9)
                    .setDefaultValue(7)
                    .setSaveConsumer(val -> cfg.tntCartSlot4 = val)
                    .build());

            // 2. 头顶血条 HUD 显示距离设置（玩家与怪物独立调节）
            ConfigCategory hudCat = builder.getOrCreateCategory(Component.literal("头顶血条显示设置"));

            hudCat.addEntry(entryBuilder.startDoubleField(
                            Component.literal("玩家 (Player) 血条最大显示距离 (格)"), cfg.playerHealthBarRange)
                    .setDefaultValue(24.0)
                    .setMin(1.0)
                    .setMax(128.0)
                    .setSaveConsumer(val -> cfg.playerHealthBarRange = val)
                    .build());

            hudCat.addEntry(entryBuilder.startDoubleField(
                            Component.literal("怪物/生物 (Mob) 血条最大显示距离 (格)"), cfg.mobHealthBarRange)
                    .setDefaultValue(12.0)
                    .setMin(1.0)
                    .setMax(128.0)
                    .setSaveConsumer(val -> cfg.mobHealthBarRange = val)
                    .build());

            // 3. 应急补给与低耐久预警
            ConfigCategory supplyCat = builder.getOrCreateCategory(Component.literal("应急补给与预警"));

            supplyCat.addEntry(entryBuilder.startBooleanToggle(
                            Component.literal("启用残血 / 低耐久屏幕预警"), cfg.emergencyAlertEnabled)
                    .setDefaultValue(true)
                    .setSaveConsumer(val -> cfg.emergencyAlertEnabled = val)
                    .build());

            supplyCat.addEntry(entryBuilder.startFloatField(
                            Component.literal("残血预警阈值 (颗心)"), cfg.lowHealthHearts)
                    .setDefaultValue(5.0f)
                    .setMin(0.5f)
                    .setMax(20.0f)
                    .setSaveConsumer(val -> cfg.lowHealthHearts = val)
                    .build());

            supplyCat.addEntry(entryBuilder.startIntSlider(
                            Component.literal("装备低耐久预警阈值 (%)"), cfg.lowDurabilityPercent, 1, 90)
                    .setDefaultValue(20)
                    .setSaveConsumer(val -> cfg.lowDurabilityPercent = val)
                    .build());

            supplyCat.addEntry(entryBuilder.startIntSlider(
                            Component.literal("经验修补目标耐久 (%)"), cfg.healthyDurabilityPercent, 20, 100)
                    .setDefaultValue(85)
                    .setSaveConsumer(val -> cfg.healthyDurabilityPercent = val)
                    .build());

            supplyCat.addEntry(entryBuilder.startIntSlider(
                            Component.literal("背包补给临时借用快捷栏格位 (1-9)"), cfg.supplyHotbarSlot, 1, 9)
                    .setDefaultValue(6)
                    .setSaveConsumer(val -> cfg.supplyHotbarSlot = val)
                    .build());

            supplyCat.addEntry(entryBuilder.startKeyCodeField(
                            Component.literal("应急补给快捷键"),
                            InputConstants.Type.KEYBOARD.getOrCreate(cfg.emergencyKey))
                    .setDefaultValue(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_R))
                    .setKeySaveConsumer(key -> cfg.emergencyKey = key.getValue())
                    .build());

            return builder.build();
        };
    }
}
