package com.attributeswap;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import org.lwjgl.glfw.GLFW;

public class AttributeSwapMod implements ClientModInitializer {
    private static KeyBinding toggleKey1;
    private static KeyBinding toggleKey2;
    private static KeyBinding toggleKey3;

    @Override
    public void onInitializeClient() {
        AttributeSwapConfig.load();

        toggleKey1 = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.attributeswap.toggle1",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                "category.attributeswap"
        ));

        toggleKey2 = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.attributeswap.toggle2",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                "category.attributeswap"
        ));

        toggleKey3 = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.attributeswap.toggle3",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                "category.attributeswap"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey1.wasPressed()) {
                togglePreset(client, 1);
            }
            while (toggleKey2.wasPressed()) {
                togglePreset(client, 2);
            }
            while (toggleKey3.wasPressed()) {
                togglePreset(client, 3);
            }
            SlotSwapper.onClientTick(client);
        });

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (world.isClient()) {
                SlotSwapper.onAttack(MinecraftClient.getInstance());
            }
            return ActionResult.PASS;
        });

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            SlotSwapper.reset();
            sendEnabledState();
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> SlotSwapper.reset());
    }

    private static void togglePreset(MinecraftClient client, int presetIndex) {
        AttributeSwapConfig cfg = AttributeSwapConfig.INSTANCE;

        if (presetIndex == 1) {
            boolean next = !cfg.enabled1;
            cfg.enabled1 = next;
            if (next) {
                cfg.enabled2 = false;
                cfg.enabled3 = false;
            }
        } else if (presetIndex == 2) {
            boolean next = !cfg.enabled2;
            cfg.enabled2 = next;
            if (next) {
                cfg.enabled1 = false;
                cfg.enabled3 = false;
            }
        } else if (presetIndex == 3) {
            boolean next = !cfg.enabled3;
            cfg.enabled3 = next;
            if (next) {
                cfg.enabled1 = false;
                cfg.enabled2 = false;
            }
        }

        AttributeSwapConfig.save();
        sendEnabledState();

        if (client.player != null) {
            boolean isOn = (presetIndex == 1 && cfg.enabled1)
                    || (presetIndex == 2 && cfg.enabled2)
                    || (presetIndex == 3 && cfg.enabled3);
            client.player.sendMessage(
                    Text.literal("AttributeSwap 预设 " + presetIndex + ": " + (isOn ? "§a已开启" : "§c已关闭")),
                    true
            );
        }
    }

    public static void sendEnabledState() {
        if (ClientPlayNetworking.canSend(AttributeSwapEnabledPayload.ID)) {
            ClientPlayNetworking.send(new AttributeSwapEnabledPayload(AttributeSwapConfig.INSTANCE.isAnyEnabled()));
        }
    }
}