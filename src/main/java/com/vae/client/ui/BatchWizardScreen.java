package com.vae.client.ui;

import com.vae.client.ClientRuleState;
import com.vae.model.BatchRule;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Standalone screen wrapper hosting {@link BatchStudioPanel} for backward compatibility.
 * Inside {@link MainWorkbenchScreen}, BatchStudioPanel is embedded directly as the
 * "批量调校" top-level workspace with zero modal stacking.
 */
public class BatchWizardScreen extends ScaledVaeScreen implements BatchStudioPanel.Host {
    private final Screen parent;
    private final BatchStudioPanel studio;
    private int winX, winY, winW, winH;
    private int closeBtnX, closeBtnY;

    public BatchWizardScreen(Screen parent, @Nullable BatchRule existingToEdit) {
        super(Component.literal("批量调校工作室"));
        this.parent = parent;
        this.studio = new BatchStudioPanel(this);
        this.studio.resetDraft(existingToEdit);
    }

    public BatchWizardScreen openAtStep(int ignoredStep) {
        return this;
    }

    @Override
    protected void init() {
        computeUiScale();
        winW = Math.min(720, vWidth - 16);
        winH = Math.min(410, vHeight - 16);
        winX = (vWidth - winW) / 2;
        winY = (vHeight - winH) / 2;
        studio.onActivated();
    }

    @Override
    protected void renderScaled(GuiGraphics gg, int mx, int my, float partialTick) {
        List<String> tip = new ArrayList<>();
        VaeDrawHelper.drawWindowFrame(gg, winX, winY, winW, winH);
        VaeDrawHelper.drawWindowHeader(gg, winX, winY, winW, "批量调校", VaeIcon.LAYERS);

        closeBtnX = winX + winW - 26;
        closeBtnY = winY + 5;
        boolean closeHov = !studio.isDropdownOpen() && VaeDrawHelper.hit(mx, my, closeBtnX, closeBtnY, 20, 15);
        VaeDrawHelper.drawIconButton(gg, closeBtnX, closeBtnY, 20, 15, VaeIcon.CLOSE, 10,
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, closeHov, true);
        if (closeHov) tip.add("关闭 (Esc)");

        studio.render(this, gg, winX, winY + 24, winW, winH - 24, mx, my, partialTick, tip);
        VaeDrawHelper.drawToast(gg, vWidth, winY + winH - 36, ClientRuleState.getActiveToast());
        if (!studio.isDropdownOpen() && !tip.isEmpty()) {
            VaeDrawHelper.drawSmoothTooltip(gg, tip, mx, my, vWidth, vHeight);
        }
    }

    @Override
    protected boolean mouseClickedScaled(double mx, double my, int button) {
        if (!studio.isDropdownOpen() && button == 0 && VaeDrawHelper.hit(mx, my, closeBtnX, closeBtnY, 20, 15)) {
            onClose();
            return true;
        }
        if (studio.mouseClicked(mx, my, button)) return true;
        return super.mouseClickedScaled(mx, my, button);
    }

    @Override
    protected boolean mouseDraggedScaled(double mx, double my, int button, double dx, double dy) {
        if (studio.mouseDragged(mx, my, button, dx, dy)) return true;
        return super.mouseDraggedScaled(mx, my, button, dx, dy);
    }

    @Override
    protected boolean mouseReleasedScaled(double mx, double my, int button) {
        studio.mouseReleased();
        return super.mouseReleasedScaled(mx, my, button);
    }

    @Override
    protected boolean mouseScrolledScaled(double mx, double my, double delta) {
        if (studio.mouseScrolled(mx, my, delta)) return true;
        return super.mouseScrolledScaled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (studio.keyPressed(keyCode, scanCode, modifiers)) return true;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (studio.charTyped(codePoint, modifiers)) return true;
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public Screen asScreen() {
        return this;
    }

    @Override
    public int screenWidth() {
        return vWidth;
    }

    @Override
    public int screenHeight() {
        return vHeight;
    }

    @Override
    public void tick() {
        studio.tick();
    }

    @Override
    public void onBatchSubmitted(String ruleId, boolean wasEditing) {
        onClose();
    }

    @Override
    public void onCancelEdit() {
        onClose();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
