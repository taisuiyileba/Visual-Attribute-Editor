package com.vae.client.ui;

import com.vae.config.VaeConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Shared base screen providing:
 * - Consistent UI proportions locked to Vanilla GUI Scale 4 regardless of the player's vanilla GUI scale setting
 * - Automatic mouse coordinate & Scissor coordinate translation
 * - Frame-accurate VaeSmoothFont physical DPI preparation
 */
public abstract class ScaledVaeScreen extends Screen {
    static final double REFERENCE_GUI_SCALE = 4.0;

    private final VaeBackgroundBlur backgroundBlur = new VaeBackgroundBlur();
    protected float uiScale = 1.0f;
    protected int vWidth;
    protected int vHeight;

    protected ScaledVaeScreen(Component title) {
        super(title);
    }

    protected void computeUiScale() {
        Minecraft mc = Minecraft.getInstance();
        double mcScale = Math.max(1.0, mc.getWindow().getGuiScale());
        int fbWidth = Math.max(1, mc.getWindow().getWidth());
        int fbHeight = Math.max(1, mc.getWindow().getHeight());
        String mode = "AUTO";
        try {
            mode = VaeConfig.CLIENT.uiScaleMode.get();
        } catch (Throwable ignored) {
        }
        uiScale = computeScaleFor(mcScale, fbWidth, fbHeight, width, height, mode);
        vWidth = (int) Math.floor(width / uiScale);
        vHeight = (int) Math.floor(height / uiScale);
    }

    /**
     * Computes the pose scale factor that reproduces the exact physical scale and virtual
     * layout proportions of Vanilla GUI Scale 4 regardless of the active vanilla GUI scale.
     */
    static float computeScaleFor(double mcScale, int fbWidth, int fbHeight, int guiWidth, int guiHeight, String mode) {
        double safeMcScale = Math.max(1.0, mcScale);
        double refWidth = Math.max(1, fbWidth) / REFERENCE_GUI_SCALE;
        double refHeight = Math.max(1, fbHeight) / REFERENCE_GUI_SCALE;

        double refUiScale;
        if ("STANDARD".equalsIgnoreCase(mode)) {
            refUiScale = 1.0;
        } else if ("COMPACT".equalsIgnoreCase(mode)) {
            refUiScale = 2.0 / REFERENCE_GUI_SCALE;
        } else {
            if (refHeight < 330.0) {
                double targetPhysical = fbHeight >= 1000 ? 2.5 : 2.0;
                refUiScale = Math.max(0.55, Math.min(1.0, targetPhysical / REFERENCE_GUI_SCALE));
            } else {
                refUiScale = 1.0;
            }
        }
        refUiScale = Math.max(0.01, Math.min(refUiScale, Math.min(refWidth / 340.0, refHeight / 265.0)));

        double targetPhysicalScale = REFERENCE_GUI_SCALE * refUiScale;
        double desired = targetPhysicalScale / safeMcScale;
        double clamped = Math.max(0.01, Math.min(desired, Math.min(guiWidth / 340.0, guiHeight / 265.0)));
        return (float) clamped;
    }

    public static String cycleScaleMode() {
        String cur = VaeConfig.CLIENT.uiScaleMode.get();
        String next = switch (cur.toUpperCase(java.util.Locale.ROOT)) {
            case "AUTO" -> "COMPACT";
            case "COMPACT" -> "STANDARD";
            default -> "AUTO";
        };
        VaeConfig.CLIENT.uiScaleMode.set(next);
        return next;
    }

    public static String getScaleModeLabel() {
        String cur = "AUTO";
        try {
            cur = VaeConfig.CLIENT.uiScaleMode.get();
        } catch (Throwable ignored) {
        }
        return switch (cur.toUpperCase(java.util.Locale.ROOT)) {
            case "COMPACT" -> "紧凑";
            case "STANDARD" -> "大字";
            default -> "自动";
        };
    }

    protected void enableScaledScissor(GuiGraphics gg, int vx1, int vy1, int vx2, int vy2) {
        gg.flush();
        int sx1 = (int) Math.floor(vx1 * uiScale);
        int sy1 = (int) Math.floor(vy1 * uiScale);
        int sx2 = (int) Math.ceil(vx2 * uiScale);
        int sy2 = (int) Math.ceil(vy2 * uiScale);
        gg.enableScissor(sx1, sy1, sx2, sy2);
    }

    protected void disableScaledScissor(GuiGraphics gg) {
        gg.flush();
        gg.disableScissor();
    }

    @Override
    public final void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        boolean blurred = backgroundBlur.render(gg);
        gg.fill(0, 0, width, height, blurred ? VaeTheme.BACKGROUND_DIM : VaeTheme.BACKGROUND_FALLBACK_DIM);
        float effPhys = (float) (Minecraft.getInstance().getWindow().getGuiScale() * uiScale);
        VaeSmoothFont.getInstance().prepare(effPhys);

        int vmx = (int) Math.floor(mouseX / uiScale);
        int vmy = (int) Math.floor(mouseY / uiScale);

        gg.pose().pushPose();
        if (Math.abs(uiScale - 1.0f) > 0.001f) {
            gg.pose().scale(uiScale, uiScale, 1.0f);
        }
        renderScaled(gg, vmx, vmy, partialTick);
        gg.flush();
        gg.pose().popPose();
    }

    @Override
    public void removed() {
        backgroundBlur.close();
        super.removed();
    }

    protected void renderWidgetsScaled(GuiGraphics gg, int vmx, int vmy, float partialTick) {
        super.render(gg, vmx, vmy, partialTick);
    }

    protected abstract void renderScaled(GuiGraphics gg, int vmx, int vmy, float partialTick);

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return mouseClickedScaled(mouseX / uiScale, mouseY / uiScale, button);
    }

    protected boolean mouseClickedScaled(double vmx, double vmy, int button) {
        return super.mouseClicked(vmx, vmy, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        return mouseDraggedScaled(mouseX / uiScale, mouseY / uiScale, button, dx / uiScale, dy / uiScale);
    }

    protected boolean mouseDraggedScaled(double vmx, double vmy, int button, double vdx, double vdy) {
        return super.mouseDragged(vmx, vmy, button, vdx, vdy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return mouseReleasedScaled(mouseX / uiScale, mouseY / uiScale, button);
    }

    protected boolean mouseReleasedScaled(double vmx, double vmy, int button) {
        return super.mouseReleased(vmx, vmy, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        return mouseScrolledScaled(mouseX / uiScale, mouseY / uiScale, delta);
    }

    protected boolean mouseScrolledScaled(double vmx, double vmy, double delta) {
        return super.mouseScrolled(vmx, vmy, delta);
    }
}
