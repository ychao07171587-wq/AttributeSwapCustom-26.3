package com.attributeswap;

import com.attributeswap.AttributeSwapConfig.LoadoutItem;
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
                    .setTitle(Component.literal("Attribute Swap 配置"));

            ConfigEntryBuilder entryBuilder = builder.entryBuilder();

            // 1. 默认配装 (1-2) 自定义
            ConfigCategory loadouts = builder.getOrCreateCategory(Component.literal("默认配装 (1-2)"));
            loadouts.addEntry(entryBuilder.startIntSlider(
                            Component.literal("当前启用配装 (1=前期 / 2=后期)"), cfg.activeLoadout, 1, 2)
                    .setDefaultValue(2)
                    .setSaveConsumer(val -> cfg.activeLoadout = val)
                    .build());
            loadouts.addEntry(entryBuilder.startKeyCodeField(
                            Component.literal("切换默认配装快捷键"),
                            InputConstants.Type.KEYBOARD.getOrCreate(cfg.loadoutSwitchKey))
                    .setDefaultValue(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_O))
                    .setKeySaveConsumer(key -> cfg.loadoutSwitchKey = key.getValue())
                    .build());

            for (int i = 0; i < 9; i++) {
                final int slot = i;
                loadouts.addEntry(entryBuilder.startEnumSelector(
                                Component.literal("配装1 (前期) 格位 " + (i + 1)),
                                LoadoutItem.class,
                                cfg.getLoadoutItem(1, i))
                        .setEnumNameProvider(e -> Component.literal(((LoadoutItem) e).displayName))
                        .setSaveConsumer(val -> cfg.setLoadoutItem(1, slot, val))
                        .build());
            }

            for (int i = 0; i < 9; i++) {
                final int slot = i;
                loadouts.addEntry(entryBuilder.startEnumSelector(
                                Component.literal("配装2 (后期) 格位 " + (i + 1)),
                                LoadoutItem.class,
                                cfg.getLoadoutItem(2, i))
                        .setEnumNameProvider(e -> Component.literal(((LoadoutItem) e).displayName))
                        .setSaveConsumer(val -> cfg.setLoadoutItem(2, slot, val))
                        .build());
            }

            // 2. 常规与时序设置
            ConfigCategory general = builder.getOrCreateCategory(Component.literal("常规与时序"));
            general.addEntry(entryBuilder.startIntSlider(
                            Component.literal("攻击前切换延迟 (Ticks)"), cfg.attackDelayTicks, 0, 10)
                    .setDefaultValue(1)
                    .setSaveConsumer(val -> cfg.attackDelayTicks = val)
                    .build());

            general.addEntry(entryBuilder.startIntSlider(
                            Component.literal("攻击后切回停留 (Ticks)"), cfg.postAttackHoldTicks, 1, 10)
                    .setDefaultValue(2)
                    .setSaveConsumer(val -> cfg.postAttackHoldTicks = val)
                    .build());

            // 3. 战斗预设 (Mode 1 ~ Mode 4)
            ConfigCategory modes = builder.getOrCreateCategory(Component.literal("战斗模式 (Mode 1-4)"));

            // Mode 1: Spear Mace
            modes.addEntry(entryBuilder.startBooleanToggle(Component.literal("启用 Mode 1"), cfg.enabled1)
                    .setDefaultValue(false).setSaveConsumer(val -> cfg.enabled1 = val).build());
            modes.addEntry(entryBuilder.startStrField(Component.literal("Mode 1 名称"), cfg.name1)
                    .setDefaultValue("Spear Mace").setSaveConsumer(val -> cfg.name1 = val).build());
            modes.addEntry(entryBuilder.startKeyCodeField(Component.literal("Mode 1 快捷键"),
                            InputConstants.Type.KEYBOARD.getOrCreate(cfg.key1))
                    .setDefaultValue(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_G))
                    .setKeySaveConsumer(key -> cfg.key1 = key.getValue()).build());
            modes.addEntry(entryBuilder.startIntSlider(Component.literal("Mode 1 主槽位 (1-9)"), cfg.primarySlot1, 1, 9)
                    .setDefaultValue(4).setSaveConsumer(val -> cfg.primarySlot1 = val).build());
            modes.addEntry(entryBuilder.startIntSlider(Component.literal("Mode 1 副槽位 (1-9)"), cfg.secondarySlot1, 1, 9)
                    .setDefaultValue(8).setSaveConsumer(val -> cfg.secondarySlot1 = val).build());

            // Mode 2: Elytra Mace
            modes.addEntry(entryBuilder.startBooleanToggle(Component.literal("启用 Mode 2"), cfg.enabled2)
                    .setDefaultValue(false).setSaveConsumer(val -> cfg.enabled2 = val).build());
            modes.addEntry(entryBuilder.startStrField(Component.literal("Mode 2 名称"), cfg.name2)
                    .setDefaultValue("Elytra Mace").setSaveConsumer(val -> cfg.name2 = val).build());
            modes.addEntry(entryBuilder.startKeyCodeField(Component.literal("Mode 2 快捷键"),
                            InputConstants.Type.KEYBOARD.getOrCreate(cfg.key2))
                    .setDefaultValue(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_H))
                    .setKeySaveConsumer(key -> cfg.key2 = key.getValue()).build());
            modes.addEntry(entryBuilder.startIntSlider(Component.literal("Mode 2 主槽位 (1-9)"), cfg.primarySlot2, 1, 9)
                    .setDefaultValue(3).setSaveConsumer(val -> cfg.primarySlot2 = val).build());
            modes.addEntry(entryBuilder.startIntSlider(Component.literal("Mode 2 副槽位 (1-9)"), cfg.secondarySlot2, 1, 9)
                    .setDefaultValue(8).setSaveConsumer(val -> cfg.secondarySlot2 = val).build());

            // Mode 3: Breach Sword Mace
            modes.addEntry(entryBuilder.startBooleanToggle(Component.literal("启用 Mode 3"), cfg.enabled3)
                    .setDefaultValue(false).setSaveConsumer(val -> cfg.enabled3 = val).build());
            modes.addEntry(entryBuilder.startStrField(Component.literal("Mode 3 名称"), cfg.name3)
                    .setDefaultValue("Breach Sword Mace").setSaveConsumer(val -> cfg.name3 = val).build());
            modes.addEntry(entryBuilder.startKeyCodeField(Component.literal("Mode 3 快捷键"),
                            InputConstants.Type.KEYBOARD.getOrCreate(cfg.key3))
                    .setDefaultValue(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_J))
                    .setKeySaveConsumer(key -> cfg.key3 = key.getValue()).build());
            modes.addEntry(entryBuilder.startIntSlider(Component.literal("Mode 3 剑/斧槽位 (1-9)"), cfg.primarySlot3, 1, 9)
                    .setDefaultValue(1).setSaveConsumer(val -> cfg.primarySlot3 = val).build());
            modes.addEntry(entryBuilder.startIntSlider(Component.literal("Mode 3 破甲重锤槽位 (1-9)"), cfg.secondarySlot3, 1, 9)
                    .setDefaultValue(8).setSaveConsumer(val -> cfg.secondarySlot3 = val).build());

            // Mode 4: Trident Mace
            modes.addEntry(entryBuilder.startBooleanToggle(Component.literal("启用 Mode 4"), cfg.enabled4)
                    .setDefaultValue(false).setSaveConsumer(val -> cfg.enabled4 = val).build());
            modes.addEntry(entryBuilder.startStrField(Component.literal("Mode 4 名称"), cfg.name4)
                    .setDefaultValue("Trident Mace").setSaveConsumer(val -> cfg.name4 = val).build());
            modes.addEntry(entryBuilder.startKeyCodeField(Component.literal("Mode 4 快捷键"),
                            InputConstants.Type.KEYBOARD.getOrCreate(cfg.key4))
                    .setDefaultValue(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_K))
                    .setKeySaveConsumer(key -> cfg.key4 = key.getValue()).build());
            modes.addEntry(entryBuilder.startIntSlider(Component.literal("Mode 4 三叉戟槽位 (1-9)"), cfg.primarySlot4, 1, 9)
                    .setDefaultValue(4).setSaveConsumer(val -> cfg.primarySlot4 = val).build());
            modes.addEntry(entryBuilder.startIntSlider(Component.literal("Mode 4 重锤槽位 (1-9)"), cfg.secondarySlot4, 1, 9)
                    .setDefaultValue(8).setSaveConsumer(val -> cfg.secondarySlot4 = val).build());

            // 4. Mode 5 瞬爆矿车
            ConfigCategory tntCategory = builder.getOrCreateCategory(Component.literal("Mode 5 瞬爆矿车"));
            tntCategory.addEntry(entryBuilder.startBooleanToggle(Component.literal("启用 Mode 5"), cfg.enabled5)
                    .setDefaultValue(false).setSaveConsumer(val -> cfg.enabled5 = val).build());
            tntCategory.addEntry(entryBuilder.startStrField(Component.literal("Mode 5 名称"), cfg.name5)
                    .setDefaultValue("Insta-Cart").setSaveConsumer(val -> cfg.name5 = val).build());
            tntCategory.addEntry(entryBuilder.startKeyCodeField(Component.literal("Mode 5 快捷键"),
                            InputConstants.Type.KEYBOARD.getOrCreate(cfg.key5))
                    .setDefaultValue(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_L))
                    .setKeySaveConsumer(key -> cfg.key5 = key.getValue()).build());
            tntCategory.addEntry(entryBuilder.startIntSlider(Component.literal("Mode 5 弓格位 (1-9)"), cfg.bowSlot5, 1, 9)
                    .setDefaultValue(3).setSaveConsumer(val -> cfg.bowSlot5 = val).build());
            tntCategory.addEntry(entryBuilder.startIntSlider(Component.literal("Mode 5 铁轨格位 (1-9)"), cfg.railSlot5, 1, 9)
                    .setDefaultValue(6).setSaveConsumer(val -> cfg.railSlot5 = val).build());
            tntCategory.addEntry(entryBuilder.startIntSlider(Component.literal("Mode 5 TNT矿车格位 (1-9)"), cfg.tntCartSlot5, 1, 9)
                    .setDefaultValue(7).setSaveConsumer(val -> cfg.tntCartSlot5 = val).build());

            // 5. 头顶血条 HUD 与应急补给 & 自动落地水
            ConfigCategory hudAndSupply = builder.getOrCreateCategory(Component.literal("血条 HUD / 应急补给 / 落地水"));
            hudAndSupply.addEntry(entryBuilder.startDoubleField(Component.literal("玩家血条显示距离 (格)"), cfg.playerHealthBarRange)
                    .setDefaultValue(20.0).setMin(1.0).setMax(64.0)
                    .setSaveConsumer(val -> cfg.playerHealthBarRange = val).build());
            hudAndSupply.addEntry(entryBuilder.startDoubleField(Component.literal("生物血条显示距离 (格)"), cfg.mobHealthBarRange)
                    .setDefaultValue(6.0).setMin(1.0).setMax(64.0)
                    .setSaveConsumer(val -> cfg.mobHealthBarRange = val).build());

            hudAndSupply.addEntry(entryBuilder.startBooleanToggle(Component.literal("开启低耐久/残血屏幕预警"), cfg.emergencyAlertEnabled)
                    .setDefaultValue(true).setSaveConsumer(val -> cfg.emergencyAlertEnabled = val).build());
            hudAndSupply.addEntry(entryBuilder.startKeyCodeField(Component.literal("应急补给快捷键"),
                            InputConstants.Type.KEYBOARD.getOrCreate(cfg.emergencyKey))
                    .setDefaultValue(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_R))
                    .setKeySaveConsumer(key -> cfg.emergencyKey = key.getValue()).build());
            hudAndSupply.addEntry(entryBuilder.startFloatField(Component.literal("残血预警阈值 (颗心)"), cfg.lowHealthHearts)
                    .setDefaultValue(5.0f).setMin(1.0f).setMax(20.0f)
                    .setSaveConsumer(val -> cfg.lowHealthHearts = val).build());
            hudAndSupply.addEntry(entryBuilder.startIntSlider(Component.literal("低耐久预警阈值 (%)"), cfg.lowDurabilityPercent, 5, 80)
                    .setDefaultValue(20).setSaveConsumer(val -> cfg.lowDurabilityPercent = val).build());
            hudAndSupply.addEntry(entryBuilder.startIntSlider(Component.literal("修补完成自动切回阈值 (%)"), cfg.healthyDurabilityPercent, 50, 100)
                    .setDefaultValue(85).setSaveConsumer(val -> cfg.healthyDurabilityPercent = val).build());
            hudAndSupply.addEntry(entryBuilder.startIntSlider(Component.literal("背包补给临时借用格位 (1-9)"), cfg.supplyHotbarSlot, 1, 9)
                    .setDefaultValue(9).setSaveConsumer(val -> cfg.supplyHotbarSlot = val).build());

            hudAndSupply.addEntry(entryBuilder.startBooleanToggle(Component.literal("开启智能自动落地水 (Auto MLG)"), cfg.autoMlgEnabled)
                    .setDefaultValue(true).setSaveConsumer(val -> cfg.autoMlgEnabled = val).build());
            hudAndSupply.addEntry(entryBuilder.startFloatField(Component.literal("自动落地水触发阈值 (预计扣血点数)"), cfg.autoMlgMinDamage)
                    .setDefaultValue(4.0f).setMin(1.0f).setMax(20.0f)
                    .setSaveConsumer(val -> cfg.autoMlgMinDamage = val).build());
            hudAndSupply.addEntry(entryBuilder.startIntSlider(
                            Component.literal("空中静止接管阈值 (Ticks，20=1秒)"), cfg.autoMlgIdleOverrideTicks, 1, 40)
                    .setDefaultValue(4)
                    .setSaveConsumer(val -> cfg.autoMlgIdleOverrideTicks = val)
                    .build());
            hudAndSupply.addEntry(entryBuilder.startBooleanToggle(
                            Component.literal("显示模组提醒字幕 (Overlay)"), cfg.showOverlayMessages)
                    .setDefaultValue(true)
                    .setSaveConsumer(val -> cfg.showOverlayMessages = val)
                    .build());

            builder.setSavingRunnable(() -> {
                AttributeSwapConfig.save();
                AttributeSwapMod.syncKeyMappingsFromConfig();
                AttributeSwapMod.sendEnabledState();
            });

            return builder.build();
        };
    }
}
