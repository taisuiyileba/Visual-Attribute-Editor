package com.vae.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.vae.VisualAttributeEditor;
import com.vae.client.ui.MainWorkbenchScreen;
import com.vae.compat.curios.CuriosBridge;
import com.vae.compat.jei.JeiBridge;
import com.vae.config.VaeConfig;
import com.vae.engine.InstanceNbtEditor;
import com.vae.engine.RuleEngine;
import com.vae.network.EditInstanceStackC2SPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

public final class ClientEvents {
    public static final KeyMapping KEY_OPEN_EDITOR = new KeyMapping(
            "key.vae.open_editor",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K,
            "key.categories.vae"
    );

    public static final KeyMapping KEY_HOVER_EDIT = new KeyMapping(
            "key.vae.hover_edit",
            KeyConflictContext.GUI,
            KeyModifier.ALT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_E,
            "key.categories.vae"
    );

    private ClientEvents() {
    }

    public static void openEditorFromCommand(boolean quickMode) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        ItemStack held = mc.player.getMainHandItem();
        if (!held.isEmpty()) {
            mc.setScreen(MainWorkbenchScreen.forInventoryItem(held, EditInstanceStackC2SPacket.SLOT_MAINHAND, quickMode));
        } else {
            mc.setScreen(MainWorkbenchScreen.openFullConsole());
        }
    }

    @Mod.EventBusSubscriber(modid = VisualAttributeEditor.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBusEvents {
        @SubscribeEvent
        public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
            event.register(KEY_OPEN_EDITOR);
            event.register(KEY_HOVER_EDIT);
        }
    }

    @Mod.EventBusSubscriber(modid = VisualAttributeEditor.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class ForgeBusEvents {
        @SubscribeEvent
        public static void onKeyInput(InputEvent.Key event) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.screen != null) return;
            while (KEY_OPEN_EDITOR.consumeClick()) {
                ItemStack held = mc.player.getMainHandItem();
                if (!held.isEmpty()) {
                    mc.setScreen(MainWorkbenchScreen.forInventoryItem(held, EditInstanceStackC2SPacket.SLOT_MAINHAND, true));
                } else {
                    ItemStack off = mc.player.getOffhandItem();
                    if (!off.isEmpty()) {
                        mc.setScreen(MainWorkbenchScreen.forInventoryItem(off, EditInstanceStackC2SPacket.SLOT_OFFHAND, true));
                    } else {
                        mc.setScreen(MainWorkbenchScreen.openFullConsole());
                    }
                }
            }
        }

        @SubscribeEvent
        public static void onScreenKeyPressed(ScreenEvent.KeyPressed.Pre event) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) return;
            Screen screen = event.getScreen();
            if (screen instanceof MainWorkbenchScreen) return;

            InputConstants.Key inputKey = InputConstants.getKey(event.getKeyCode(), event.getScanCode());
            if (!KEY_HOVER_EDIT.isActiveAndMatches(inputKey)) return;

            // 1. Check hovered slot in any container / inventory / Curios screen
            if (screen instanceof AbstractContainerScreen<?> containerScreen) {
                Slot slot = containerScreen.getSlotUnderMouse();
                if (slot != null && slot.hasItem()) {
                    ItemStack hovered = slot.getItem();
                    CuriosBridge.CurioSlotRef curioRef = CuriosBridge.resolveCurioSlot(slot);
                    if (curioRef != null) {
                        mc.setScreen(MainWorkbenchScreen.forCurioItem(hovered, curioRef.slotId(), curioRef.index(), false));
                        event.setCanceled(true);
                        return;
                    }
                    int playerInvSlot = -999;
                    if (slot.container instanceof Inventory) {
                        playerInvSlot = slot.getSlotIndex();
                    }
                    mc.setScreen(MainWorkbenchScreen.forInventoryItem(hovered, playerInvSlot, false));
                    event.setCanceled(true);
                    return;
                }
            }

            // 2. Check JEI hovered ingredient (always opens Global Rule mode)
            ItemStack jeiStack = JeiBridge.getHoveredJeiStack();
            if (!jeiStack.isEmpty()) {
                mc.setScreen(MainWorkbenchScreen.forGlobalItem(jeiStack));
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void onItemTooltip(ItemTooltipEvent event) {
            if (!VaeConfig.CLIENT.showModifiedBadgeInTooltip.get()) return;
            ItemStack stack = event.getItemStack();
            if (stack.isEmpty()) return;
            boolean hasInstance = InstanceNbtEditor.hasInstanceSnapshot(stack);
            boolean hasGlobal = RuleEngine.getInstance().isItemModified(stack.getItem());
            if (hasInstance) {
                event.getToolTip().add(Component.literal("✦ 属性编辑器 · 单件定制属性 (按 Alt+E 调整/还原)")
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
            } else if (hasGlobal) {
                event.getToolTip().add(Component.literal("✦ 属性编辑器 · 全局规则已生效 (按 Alt+E 调整)")
                        .withStyle(ChatFormatting.AQUA));
            }
        }
    }
}
