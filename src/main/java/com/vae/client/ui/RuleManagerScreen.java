package com.vae.client.ui;

import com.vae.client.ClientRuleState;
import com.vae.model.BatchRule;
import com.vae.model.RulePreset;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Standalone screen wrapper hosting {@link RuleLedgerPanel} for backward compatibility.
 * Inside {@link MainWorkbenchScreen}, RuleLedgerPanel is embedded directly as the
 * "规则账本" top-level workspace with seamless jumps to Equipment Editor and Batch Studio.
 */
public class RuleManagerScreen extends ScaledVaeScreen implements RuleLedgerPanel.Host {
    private final Screen parent;
    private final RuleLedgerPanel ledger;
    private int winX, winY, winW, winH;
    private int closeBtnX, closeBtnY;

    public RuleManagerScreen(Screen parent) {
        super(Component.literal("规则账本与备份"));
        this.parent = parent;
        this.ledger = new RuleLedgerPanel(this);
    }

    public RuleManagerScreen openAtTab(int targetTab) {
        // Map legacy tab index (0=batch, 1=single, 2=backups, 3=presets) cleanly
        int mapped = switch (targetTab) {
            case 2 -> 3;
            case 3 -> 2;
            default -> targetTab;
        };
        ledger.selectTab(mapped);
        return this;
    }

    @Override
    protected void init() {
        computeUiScale();
        winW = Math.min(720, vWidth - 16);
        winH = Math.min(410, vHeight - 16);
        winX = (vWidth - winW) / 2;
        winY = (vHeight - winH) / 2;
        ledger.onActivated();
    }

    @Override
    protected void renderScaled(GuiGraphics gg, int mx, int my, float partialTick) {
        List<String> tip = new ArrayList<>();
        VaeDrawHelper.drawWindowFrame(gg, winX, winY, winW, winH);
        VaeDrawHelper.drawWindowHeader(gg, winX, winY, winW, "规则账本", VaeIcon.DATA);

        closeBtnX = winX + winW - 26;
        closeBtnY = winY + 5;
        boolean closeHov = !ledger.isDropdownOpen() && VaeDrawHelper.hit(mx, my, closeBtnX, closeBtnY, 20, 15);
        VaeDrawHelper.drawIconButton(gg, closeBtnX, closeBtnY, 20, 15, VaeIcon.CLOSE, 10,
                VaeDrawHelper.ButtonTone.STONE, VaeTheme.TEXT_SECONDARY, closeHov, true);
        if (closeHov) tip.add("关闭 (Esc)");

        ledger.render(this, gg, winX, winY + 24, winW, winH - 24, mx, my, partialTick, tip);
        VaeDrawHelper.drawToast(gg, vWidth, winY + winH - 10, ClientRuleState.getActiveToast());
        if (!ledger.isDropdownOpen() && !tip.isEmpty()) {
            VaeDrawHelper.drawSmoothTooltip(gg, tip, mx, my, vWidth, vHeight);
        }
    }

    @Override
    public void tick() {
        ledger.tick();
    }

    @Override
    protected boolean mouseClickedScaled(double mx, double my, int button) {
        if (!ledger.isDropdownOpen() && button == 0 && VaeDrawHelper.hit(mx, my, closeBtnX, closeBtnY, 20, 15)) {
            onClose();
            return true;
        }
        if (ledger.mouseClicked(mx, my, button)) return true;
        return super.mouseClickedScaled(mx, my, button);
    }

    @Override
    protected boolean mouseDraggedScaled(double mx, double my, int button, double dx, double dy) {
        if (ledger.mouseDragged(mx, my, button, dx, dy)) return true;
        return super.mouseDraggedScaled(mx, my, button, dx, dy);
    }

    @Override
    protected boolean mouseReleasedScaled(double mx, double my, int button) {
        ledger.mouseReleased();
        return super.mouseReleasedScaled(mx, my, button);
    }

    @Override
    protected boolean mouseScrolledScaled(double mx, double my, double delta) {
        if (ledger.mouseScrolled(mx, my, delta)) return true;
        return super.mouseScrolledScaled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (ledger.keyPressed(keyCode, scanCode, modifiers)) return true;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (ledger.charTyped(codePoint, modifiers)) return true;
        return super.charTyped(codePoint, modifiers);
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
    public void openBatchForNew() {
        minecraft.setScreen(new BatchWizardScreen(this, null));
    }

    @Override
    public void openBatchForEdit(BatchRule rule) {
        minecraft.setScreen(new BatchWizardScreen(this, rule));
    }

    @Override
    public void openItemInEditor(Item item) {
        minecraft.setScreen(MainWorkbenchScreen.forGlobalItem(new ItemStack(item)));
    }

    @Override
    @Nullable
    public String currentEditorItemName() {
        return null;
    }

    @Override
    public void applyPresetToCurrentItem(RulePreset preset) {
        // Standalone screen has no bound item context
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
