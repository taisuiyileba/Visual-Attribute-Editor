package com.vae.client.ui;

import com.vae.compat.NbtPropertyDef;
import com.vae.compat.VanillaNbtCompatAdapter;
import com.vae.compat.apotheosis.ApotheosisBridge;
import com.vae.compat.apotheosis.ApotheosisCompatAdapter;
import com.vae.compat.apotheosis.ApotheosisRuleData;
import com.vae.compat.apotheosis.ApotheosisRuleData.AffixEntry;
import com.vae.compat.apotheosis.ApotheosisRuleData.GemSlotEntry;
import com.vae.compat.enchantment.EnchantmentBridge;
import com.vae.compat.enchantment.EnchantmentBridge.EnchantmentInfo;
import com.vae.compat.enchantment.EnchantmentCompatAdapter;
import com.vae.compat.enchantment.EnchantmentRuleData;
import com.vae.compat.enchantment.EnchantmentRuleData.EnchantmentEntry;
import com.vae.compat.irons.IronsSpellbooksBridge;
import com.vae.compat.irons.IronsSpellbooksBridge.SpellContainerState;
import com.vae.compat.irons.IronsSpellbooksCompatAdapter;
import com.vae.compat.irons.SpellBindingRuleData.SpellEntry;
import com.vae.engine.InstanceNbtEditor;
import com.vae.engine.ItemClassifier;
import com.vae.engine.RuleEngine;
import com.vae.model.AttributeOperationMode;
import com.vae.model.AttributeRuleEntry;
import com.vae.model.NbtPropertyRule;
import com.vae.model.SlotTarget;
import com.vae.semantics.AttributeCategory;
import com.vae.semantics.AttributeSemantic;
import com.vae.semantics.AttributeSemanticRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Unified Live Inspector (right panel of the Equipment Editor):
 * - Tab 0 (Default): Collapsible Minecraft Tooltip preview (expanded by default) +
 *   collapsible Combat & Character Impact comparisons (collapsed by default).
 * - Tab 1 (Advanced View only): Raw modifier UUIDs & item SNBT readout.
 */
final class WorkbenchAnalysis {
    private static final String ATTACK_DAMAGE = "minecraft:generic.attack_damage";
    private static final String ATTACK_SPEED = "minecraft:generic.attack_speed";
    private static final String MAX_HEALTH = "minecraft:generic.max_health";

    record NbtPreviewEntry(
            String adapterId,
            String key,
            String label,
            NbtPropertyDef.ValueType valueType,
            double origNum,
            double curNum,
            boolean origBool,
            boolean curBool,
            boolean modified
    ) {
    }

    record ApotheosisPreview(
            boolean supported,
            boolean gemItem,
            int origSockets,
            int curSockets,
            int origEffectiveSockets,
            int curEffectiveSockets,
            boolean socketsModified,
            ApotheosisRuleData origProfile,
            @Nullable ApotheosisRuleData draftProfile
    ) {
        int emptyEffectiveSockets(int filled) {
            return Math.max(0, curEffectiveSockets - filled);
        }
    }

    private final int[] offsets = new int[2];
    private final VaeScrollbar scrollbar = new VaeScrollbar();
    private int tab; // 0 = Unified Live Inspector, 1 = Raw Data (Advanced mode only)
    private boolean stale = true;
    private Map<String, List<RuleEngine.ModifierState>> original = Map.of();
    private Map<String, List<RuleEngine.ModifierState>> preview = Map.of();
    private final List<String> tooltipLines = new ArrayList<>();
    private final List<Comparison> comparisons = new ArrayList<>();
    private boolean tooltipCollapsed = false;
    private boolean comparisonsCollapsed = true;
    private int tipHeaderX, tipHeaderY, tipHeaderW, tipHeaderH;
    private int compHeaderX, compHeaderY, compHeaderW, compHeaderH;
    private List<String> data = List.of();
    private int dataWidth;

    int tab() {
        return tab;
    }

    void selectTab(int tab) {
        this.tab = Mth.clamp(tab, 0, 1);
    }

    void ensureTabForMode(boolean advancedMode) {
        if (!advancedMode && tab != 0) {
            tab = 0;
        }
    }

    void scroll(int shift) {
        offsets[tab] = Math.max(0, offsets[tab] + shift);
    }

    boolean mouseClicked(double mx, double my, int button) {
        if (scrollbar.mouseClicked(mx, my, button, s -> offsets[tab] = s)) return true;
        if (tab == 0 && button == 0) {
            if (tipHeaderW > 0 && VaeDrawHelper.hit(mx, my, tipHeaderX, tipHeaderY, tipHeaderW, tipHeaderH)) {
                tooltipCollapsed = !tooltipCollapsed;
                return true;
            }
            if (compHeaderW > 0 && VaeDrawHelper.hit(mx, my, compHeaderX, compHeaderY, compHeaderW, compHeaderH)) {
                comparisonsCollapsed = !comparisonsCollapsed;
                return true;
            }
        }
        return false;
    }

    boolean mouseDragged(double my) {
        return scrollbar.mouseDragged(my, s -> offsets[tab] = s);
    }

    boolean mouseReleased() {
        return scrollbar.mouseReleased();
    }

    void invalidate() {
        stale = true;
    }

    void render(ScaledVaeScreen screen, GuiGraphics gg, int x, int y, int w, int h, int mx, int my, ItemStack stack,
                SlotTarget slot, String itemId, boolean instance,
                Supplier<List<AttributeRuleEntry>> candidate,
                Supplier<List<NbtPropertyRule>> candidateNbt,
                List<NbtPreviewEntry> nbtEntries,
                List<EnchantmentEntry> origEnchants, @Nullable List<EnchantmentEntry> draftEnchants,
                @Nullable SpellContainerState origSpells, @Nullable SpellContainerState draftSpells,
                @Nullable ApotheosisPreview apothPreview,
                boolean draft, List<String> tip) {
        if (h <= 0 || w <= 16) return;
        if (stale) {
            refresh(stack, slot, itemId, instance, candidate, candidateNbt, nbtEntries, origEnchants, draftEnchants,
                    origSpells, draftSpells, apothPreview, draft);
            dataWidth = 0;
            stale = false;
        }

        if (tab == 0) {
            renderUnifiedInspector(screen, gg, x, y, w, h, mx, my, stack, slot, instance, draftSpells, tip);
        } else {
            if (dataWidth != w) {
                data = describeData(stack, w - 16, origEnchants, draftEnchants, apothPreview, draft);
                dataWidth = w;
            }
            renderData(screen, gg, x, y, w, h, mx, my);
        }
    }

    private void refresh(ItemStack stack, SlotTarget slot, String itemId, boolean instance,
                         Supplier<List<AttributeRuleEntry>> candidate,
                         Supplier<List<NbtPropertyRule>> candidateNbt,
                         List<NbtPreviewEntry> nbtEntries,
                         List<EnchantmentEntry> origEnchants, @Nullable List<EnchantmentEntry> draftEnchants,
                         @Nullable SpellContainerState origSpells, @Nullable SpellContainerState draftSpells,
                         @Nullable ApotheosisPreview apothPreview,
                         boolean draft) {
        RuleEngine engine = RuleEngine.getInstance();
        original = engine.getBaselineModifiers(stack, slot);
        if (!draft) {
            preview = InstanceNbtEditor.isInstanceLocked(stack) ? original : engine.inspectWithTrace(stack, slot).finalModifiers;
        } else {
            List<NbtPropertyRule> apothRules = hasApotheosisDraft(apothPreview)
                    ? candidateNbt.get().stream()
                            .filter(rule -> ApotheosisCompatAdapter.isSocketsRule(rule) || ApotheosisCompatAdapter.isProfileRule(rule))
                            .toList()
                    : List.of();
            preview = previewDraftModifiers(engine, stack, slot, itemId, instance, candidate.get(), apothRules);
        }

        buildTooltipPreview(stack, slot, nbtEntries, origEnchants, draftEnchants, origSpells, draftSpells, apothPreview, draft);
        buildPracticalComparisons(stack, nbtEntries, origEnchants, draftEnchants, origSpells, draftSpells, apothPreview);
    }

    static boolean hasApotheosisDraft(@Nullable ApotheosisPreview apoth) {
        return apoth != null && apoth.supported() && !apoth.gemItem()
                && (apoth.socketsModified() || (apoth.draftProfile() != null
                && ApotheosisRuleData.countProfileDiffs(apoth.origProfile(), apoth.draftProfile()) > 0));
    }

    private Map<String, List<RuleEngine.ModifierState>> previewDraftModifiers(
            RuleEngine engine, ItemStack stack, SlotTarget slot, String itemId, boolean instance,
            List<AttributeRuleEntry> attrs, List<NbtPropertyRule> apothRules) {
        if (instance) {
            if (!apothRules.isEmpty() || (slot != null && slot.isVanilla() && !attrs.isEmpty())) {
                // On invalidation only, replay persistence on a disposable stack, then let Forge
                // add live modifiers once. This also models ordinary edits layered with live bonuses.
                var result = InstanceNbtEditor.applyInstanceEdits(stack.copy(), slot, attrs, apothRules);
                return result.status() == InstanceNbtEditor.EditStatus.APPLIED
                        ? engine.getBaselineModifiers(result.stack(), slot)
                        : original;
            }
            List<RuleEngine.CompiledStep> steps = attrs.stream()
                    .map(entry -> new RuleEngine.CompiledStep("", false, entry)).toList();
            return RuleEngine.evaluatePure(itemId, slot, original, steps).finalModifiers;
        }
        if (!apothRules.isEmpty()) {
            ItemStack probe = stack.copy();
            var adapter = new ApotheosisCompatAdapter();
            for (NbtPropertyRule rule : apothRules) {
                if (!adapter.applyRule(probe, rule)) {
                    return engine.previewWithCustomEntries(stack, slot, attrs).finalModifiers;
                }
            }
            return engine.previewWithCustomEntries(probe, slot, attrs).finalModifiers;
        }
        return engine.previewWithCustomEntries(stack, slot, attrs).finalModifiers;
    }

    private void renderUnifiedInspector(ScaledVaeScreen screen, GuiGraphics gg, int x, int y, int w, int h,
                                        int mx, int my, ItemStack stack, SlotTarget slot, boolean instance,
                                        @Nullable SpellContainerState draftSpells, List<String> tip) {
        tipHeaderW = 0;
        compHeaderW = 0;
        boolean validSlot = ItemClassifier.isSlotNaturallyValid(stack, slot);

        int secHeaderH = 19;
        int lineH = 12;
        List<String> wrapped = tooltipCollapsed ? List.of() : wrapTooltipLines(w - 14);
        int tooltipBoxH = tooltipCollapsed ? 0 : Math.max(34, wrapped.size() * lineH + 12);
        List<String> warnLines = validSlot ? List.of()
                : VaeDrawHelper.wrap("非常规槽位：此物品通常无法佩戴在「" + slot.getDisplayName() + "」", Math.max(40, w - 26));
        int warnBoxH = warnLines.isEmpty() ? 0 : (warnLines.size() * 11 + 10);

        int compPitch = 34;
        boolean hasComparisons = !comparisons.isEmpty();
        int compListH = (hasComparisons && !comparisonsCollapsed) ? (comparisons.size() * compPitch + 4) : 0;

        int totalContentH = secHeaderH
                + (tooltipBoxH > 0 ? 3 + tooltipBoxH : 0)
                + (warnBoxH > 0 ? 6 + warnBoxH : 0)
                + (hasComparisons ? 6 + secHeaderH + (compListH > 0 ? 3 + compListH : 0) : 0)
                + 4;

        boolean needsScroll = totalContentH > h;
        int contentW = needsScroll ? (w - VaeScrollbar.BAR_WIDTH - 4) : w;
        if (needsScroll) {
            wrapped = tooltipCollapsed ? List.of() : wrapTooltipLines(contentW - 14);
            tooltipBoxH = tooltipCollapsed ? 0 : Math.max(34, wrapped.size() * lineH + 12);
            warnLines = validSlot ? List.of()
                    : VaeDrawHelper.wrap("非常规槽位：此物品通常无法佩戴在「" + slot.getDisplayName() + "」", Math.max(40, contentW - 26));
            warnBoxH = warnLines.isEmpty() ? 0 : (warnLines.size() * 11 + 10);
            totalContentH = secHeaderH
                    + (tooltipBoxH > 0 ? 3 + tooltipBoxH : 0)
                    + (warnBoxH > 0 ? 6 + warnBoxH : 0)
                    + (hasComparisons ? 6 + secHeaderH + (compListH > 0 ? 3 + compListH : 0) : 0)
                    + 4;
        }

        int scrollStep = 14;
        int maxScrollPx = Math.max(0, totalContentH - h);
        int maxScrollSteps = (maxScrollPx + scrollStep - 1) / scrollStep;
        offsets[0] = Mth.clamp(offsets[0], 0, maxScrollSteps);
        int scrollPx = Math.min(maxScrollPx, offsets[0] * scrollStep);

        boolean inClip = my >= y && my < y + h;
        int localMy = inClip ? my : -1;

        screen.enableScaledScissor(gg, x, y, x + w, y + h);
        int curY = y - scrollPx;

        // 1. Collapsible Item Tooltip Preview Header (expanded by default)
        boolean tipHov = VaeDrawHelper.hit(mx, localMy, x, curY, contentW, secHeaderH);
        VaeDrawHelper.drawRecessedWell(gg, x, curY, contentW, secHeaderH,
                tipHov ? VaeTheme.BG_ROW_HOVER : VaeTheme.BG_HEADER, false);
        (tooltipCollapsed ? VaeIcon.CHEVRON_RIGHT : VaeIcon.CHEVRON_DOWN).drawCentered(
                gg, x + 9f, curY + secHeaderH * 0.5f, 8f, VaeTheme.BRASS_TEXT);
        VaeDrawHelper.drawText(gg, "物品提示", x + 17, VaeDrawHelper.centeredTextY(curY, secHeaderH), VaeTheme.TEXT_SECONDARY);
        String scopeTxt = instance ? "仅此一件" : "所有同类";
        int sw = VaeDrawHelper.textWidth(scopeTxt);
        VaeDrawHelper.drawText(gg, scopeTxt, x + contentW - sw - 6, VaeDrawHelper.centeredTextY(curY, secHeaderH),
                instance ? VaeTheme.ACCENT_PURPLE : VaeTheme.TEXT_MUTED);
        int clipTop = Math.max(curY, y);
        int clipBot = Math.min(curY + secHeaderH, y + h);
        if (clipBot > clipTop) {
            tipHeaderX = x;
            tipHeaderY = clipTop;
            tipHeaderW = contentW;
            tipHeaderH = clipBot - clipTop;
        }
        if (tipHov && tip.isEmpty()) {
            tip.add(tooltipCollapsed ? "点击展开物品提示预览" : "点击折叠物品提示预览");
        }
        curY += secHeaderH;

        if (!tooltipCollapsed) {
            curY += 3;
            VaeDrawHelper.drawMcTooltipBox(gg, x, curY, contentW, tooltipBoxH);
            int ly = curY + 6;
            for (String line : wrapped) {
                if (!line.isEmpty()) {
                    VaeDrawHelper.drawText(gg, line, x + 7, ly, VaeTheme.TEXT_PRIMARY);
                }
                ly += lineH;
            }
            curY += tooltipBoxH;
        }

        // 2. Inline amber notice if slot is unusual
        if (!warnLines.isEmpty()) {
            curY += 6;
            VaeDrawHelper.drawRecessedWell(gg, x, curY, contentW, warnBoxH, VaeTheme.BG_WARNING, false);
            VaeIcon.WARNING.drawCentered(gg, x + 10f, curY + 9.5f, 9f, VaeTheme.ACCENT_GOLD);
            int wy = curY + 5;
            for (String wl : warnLines) {
                VaeDrawHelper.drawText(gg, wl, x + 19, wy, VaeTheme.ACCENT_GOLD);
                wy += 11;
            }
            curY += warnBoxH;
        }

        // 3. Collapsible Combat & Character Impact section (collapsed by default)
        if (hasComparisons) {
            curY += 6;
            boolean compHov = VaeDrawHelper.hit(mx, localMy, x, curY, contentW, secHeaderH);
            VaeDrawHelper.drawRecessedWell(gg, x, curY, contentW, secHeaderH,
                    compHov ? VaeTheme.BG_ROW_HOVER : VaeTheme.BG_HEADER, false);
            (comparisonsCollapsed ? VaeIcon.CHEVRON_RIGHT : VaeIcon.CHEVRON_DOWN).drawCentered(
                    gg, x + 9f, curY + secHeaderH * 0.5f, 8f, VaeTheme.BRASS_TEXT);
            VaeDrawHelper.drawText(gg, "实战变化", x + 17, VaeDrawHelper.centeredTextY(curY, secHeaderH), VaeTheme.TEXT_SECONDARY);
            long changedCount = comparisons.stream().filter(c -> Math.abs(c.after() - c.before()) > 0.00001).count();
            if (changedCount > 0) {
                String badge = changedCount + " 项变动";
                int bw = VaeDrawHelper.textWidth(badge);
                VaeDrawHelper.drawText(gg, badge, x + contentW - bw - 6, VaeDrawHelper.centeredTextY(curY, secHeaderH), VaeTheme.ACCENT_GREEN);
            } else {
                String cnt = comparisons.size() + " 项";
                int cw = VaeDrawHelper.textWidth(cnt);
                VaeDrawHelper.drawText(gg, cnt, x + contentW - cw - 6, VaeDrawHelper.centeredTextY(curY, secHeaderH), VaeTheme.TEXT_MUTED);
            }
            int cTop = Math.max(curY, y);
            int cBot = Math.min(curY + secHeaderH, y + h);
            if (cBot > cTop) {
                compHeaderX = x;
                compHeaderY = cTop;
                compHeaderW = contentW;
                compHeaderH = cBot - cTop;
            }
            if (compHov && tip.isEmpty()) {
                tip.add(comparisonsCollapsed ? "点击展开实战数值变化对比" : "点击折叠实战数值变化对比");
            }
            curY += secHeaderH;

            if (!comparisonsCollapsed) {
                curY += 3;
                int wellH = comparisons.size() * compPitch + 4;
                VaeDrawHelper.drawRecessedWell(gg, x, curY, contentW, wellH);
                int innerX = x + 2;
                int innerW = contentW - 4;
                int rowY = curY + 2;
                for (int i = 0; i < comparisons.size(); i++) {
                    Comparison row = comparisons.get(i);
                    renderComparisonRow(gg, row, i, innerX, rowY, innerW, compPitch);
                    rowY += compPitch;
                }
            }
        }

        screen.disableScaledScissor(gg);
        if (needsScroll) {
            int visibleSteps = Math.max(1, h / scrollStep);
            int totalSteps = visibleSteps + maxScrollSteps;
            scrollbar.draw(gg, x + w - VaeScrollbar.BAR_WIDTH, y, h, offsets[0], visibleSteps, totalSteps, mx, my);
        } else {
            scrollbar.reset();
        }
    }

    private List<String> wrapTooltipLines(int maxWidth) {
        int safeW = Math.max(40, maxWidth);
        List<String> out = new ArrayList<>();
        for (String line : tooltipLines) {
            if (line.isEmpty()) out.add("");
            else out.addAll(VaeDrawHelper.wrap(line, safeW));
        }
        return out;
    }

    private void renderComparisonRow(GuiGraphics gg, Comparison row, int idx, int x, int y, int w, int pitch) {
        double change = row.after() - row.before();
        boolean unchanged = Math.abs(change) < 0.00001;
        boolean improved = row.higherIsBetter() ? change > 0 : change < 0;
        int color = unchanged ? VaeTheme.TEXT_MUTED : improved ? VaeTheme.ACCENT_GREEN : VaeTheme.ACCENT_RED;

        int rowBg = (idx % 2 == 0) ? VaeTheme.BG_ROW : VaeTheme.BG_ROW_ALT;
        gg.fill(x, y, x + w, y + pitch - 1, rowBg);
        VaeDrawHelper.drawRowSeparator(gg, x, y + pitch - 1, w);

        if (row.attrId() != null) {
            VaeAttributeIcons.drawAttributeIcon(gg, row.attrId(), x + 5, y + 4, 10);
        } else if (EnchantmentCompatAdapter.ADAPTER_ID.equals(row.adapterId())) {
            VaeIcon.SPARKLE.drawCentered(gg, x + 10f, y + 9f, 10f,
                    "curse".equals(row.nbtKey()) ? VaeTheme.ACCENT_RED : VaeTheme.ACCENT_PURPLE);
        } else if (ApotheosisCompatAdapter.ADAPTER_ID.equals(row.adapterId())) {
            VaeIcon.GEM.drawCentered(gg, x + 10f, y + 9f, 10f, VaeTheme.ACCENT_COPPER);
        } else if (row.adapterId() != null) {
            VaeAttributeIcons.drawNbtIcon(gg, row.adapterId(), row.nbtKey(), x + 5, y + 4, 10);
        } else if ("绑定法术".equals(row.label())) {
            VaeIcon.LINK.drawCentered(gg, x + 10f, y + 9f, 10f, VaeTheme.ACCENT_PURPLE);
        } else if ("DPS".equals(row.label())) {
            VaeAttributeIcons.drawDpsIcon(gg, x + 5, y + 4, 10);
        }

        int rightX = x + w - 5;
        if (!unchanged) {
            rightX -= 10;
            (change > 0 ? VaeIcon.ARROW_UP : VaeIcon.ARROW_DOWN).drawCentered(gg, rightX + 4.5f, y + 9f, 8.5f, color);
            rightX -= 3;
        }
        if (!row.hint().isBlank()) {
            int hw = VaeDrawHelper.textWidth(row.hint());
            if (rightX - hw > x + 44) {
                rightX -= hw;
                VaeDrawHelper.drawText(gg, row.hint(), rightX, y + 4, unchanged ? VaeTheme.TEXT_MUTED : color);
                rightX -= 4;
            }
        }
        int labelX = x + 18;
        VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(row.label(), Math.max(20, rightX - labelX)),
                labelX, y + 4, unchanged ? VaeTheme.TEXT_SECONDARY : VaeTheme.TEXT_PRIMARY);

        String valLine = unchanged ? row.afterText() : (row.beforeText() + " → " + row.afterText());
        VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(valLine, w - 12), x + 6, y + 15, color);

        int barX = x + 6;
        int barW = Math.max(12, w - 12);
        gg.fill(barX, y + 27, barX + barW, y + 30, VaeTheme.BG_INPUT);
        double scale = Math.max(Math.abs(row.before()), Math.abs(row.after()));
        if (Double.isFinite(scale) && scale > 0) {
            int beforeW = (int) Math.round(Math.abs(row.before()) / scale * barW);
            int afterW = (int) Math.round(Math.abs(row.after()) / scale * barW);
            if (beforeW > 0) gg.fill(barX, y + 27, barX + beforeW, y + 28, VaeTheme.TEXT_MUTED);
            if (afterW > 0) gg.fill(barX, y + 28, barX + afterW, y + 30, unchanged ? VaeTheme.BEVEL_LIGHT : color);
        }
    }

    private void buildTooltipPreview(ItemStack stack, SlotTarget slot, List<NbtPreviewEntry> nbtEntries,
                                     List<EnchantmentEntry> origEnchants, @Nullable List<EnchantmentEntry> draftEnchants,
                                     @Nullable SpellContainerState origSpells, @Nullable SpellContainerState draftSpells,
                                     @Nullable ApotheosisPreview apoth,
                                     boolean draft) {
        tooltipLines.clear();
        List<EnchantmentEntry> stackEnchants = draftEnchants != null ? draftEnchants : EnchantmentBridge.readEnchantments(stack);
        ChatFormatting rarityColor = stack.getRarity().color;
        if (!stackEnchants.isEmpty() && stack.getRarity() == Rarity.COMMON) {
            rarityColor = ChatFormatting.AQUA;
        }
        String rarityCode = rarityColor != null ? "§" + rarityColor.getChar() : "§f";
        String titleName = stack.getHoverName().getString();
        if (apoth != null && apoth.supported()) {
            ApotheosisRuleData curProfile = apoth.draftProfile() != null ? apoth.draftProfile() : apoth.origProfile();
            if (curProfile != null && !curProfile.rarityId.isEmpty()) {
                rarityCode = nearestChatColorCode(ApotheosisBridge.getRarityColor(curProfile.rarityId));
            }
            if (apoth.gemItem() && curProfile != null && !curProfile.gemItemId.isEmpty()) {
                titleName = ApotheosisBridge.getGemDisplayName(curProfile.gemItemId, curProfile.rarityId);
            }
        }
        tooltipLines.add(rarityCode + titleName + (draft ? " §6●" : ""));

        // Authentic Minecraft order: enchantments appear directly beneath item name
        if (draftEnchants != null) {
            Map<String, Integer> origMap = EnchantmentRuleData.toLevelMap(origEnchants);
            Set<String> keptIds = new LinkedHashSet<>();
            for (EnchantmentEntry e : draftEnchants) {
                if (e == null || e.enchantmentId == null || e.enchantmentId.isBlank()) continue;
                String lowId = e.enchantmentId.toLowerCase(Locale.ROOT);
                keptIds.add(lowId);
                EnchantmentInfo info = EnchantmentBridge.getInfo(e.enchantmentId, stack);
                String name = info != null ? info.displayName() : EnchantmentBridge.getDisplayName(e.enchantmentId);
                int maxLv = info != null ? info.maxLevel() : 5;
                boolean curse = info != null && info.curse();
                String baseCol = curse ? "§c" : "§7";
                Integer oldLv = origMap.get(lowId);
                if (oldLv == null) {
                    tooltipLines.add(baseCol + EnchantmentRuleData.formatDisplayName(name, e.level, maxLv) + " §a★");
                } else if (oldLv != e.level) {
                    String nextCol = e.level > oldLv ? "§a" : "§c";
                    tooltipLines.add(baseCol + name + " §8" + EnchantmentRuleData.formatLevel(oldLv)
                            + " → " + nextCol + EnchantmentRuleData.formatLevel(e.level));
                } else {
                    tooltipLines.add(baseCol + EnchantmentRuleData.formatDisplayName(name, e.level, maxLv));
                }
            }
            if (origEnchants != null) {
                for (EnchantmentEntry old : origEnchants) {
                    if (old == null || old.enchantmentId == null) continue;
                    if (!keptIds.contains(old.enchantmentId.toLowerCase(Locale.ROOT))) {
                        EnchantmentInfo info = EnchantmentBridge.getInfo(old.enchantmentId, stack);
                        String name = info != null ? info.displayName() : EnchantmentBridge.getDisplayName(old.enchantmentId);
                        int maxLv = info != null ? info.maxLevel() : 5;
                        tooltipLines.add("§c× §8" + EnchantmentRuleData.formatDisplayName(name, old.level, maxLv));
                    }
                }
            }
        } else if (!stackEnchants.isEmpty()) {
            for (EnchantmentEntry e : stackEnchants) {
                EnchantmentInfo info = EnchantmentBridge.getInfo(e.enchantmentId, stack);
                String name = info != null ? info.displayName() : EnchantmentBridge.getDisplayName(e.enchantmentId);
                int maxLv = info != null ? info.maxLevel() : 5;
                boolean curse = info != null && info.curse();
                tooltipLines.add((curse ? "§c" : "§7") + EnchantmentRuleData.formatDisplayName(name, e.level, maxLv));
            }
        }

        boolean unbreakable = false;
        boolean unbreakableChanged = false;
        NbtPreviewEntry durabilityEntry = null;
        List<NbtPreviewEntry> specialNbt = new ArrayList<>();
        for (NbtPreviewEntry entry : nbtEntries) {
            if (VanillaNbtCompatAdapter.ADAPTER_ID.equals(entry.adapterId())
                    && VanillaNbtCompatAdapter.PROP_UNBREAKABLE.equals(entry.key())) {
                unbreakable = entry.curBool();
                unbreakableChanged = entry.modified() && (entry.origBool() != entry.curBool());
            } else if (VanillaNbtCompatAdapter.ADAPTER_ID.equals(entry.adapterId())
                    && VanillaNbtCompatAdapter.PROP_MAX_DAMAGE.equals(entry.key())) {
                durabilityEntry = entry;
            } else {
                specialNbt.add(entry);
            }
        }
        if (unbreakable) {
            tooltipLines.add("§9无法破坏" + (unbreakableChanged ? " §a★" : ""));
        }

        Set<String> allIds = new LinkedHashSet<>(original.keySet());
        allIds.addAll(preview.keySet());
        if (!allIds.isEmpty()) {
            tooltipLines.add("");
            String slotHeader = slot.isVanilla() ? "在" + slot.getDisplayName() + "时:" : "佩戴在 " + slot.getDisplayName() + " 时:";
            tooltipLines.add("§7" + slotHeader);
            for (String id : allIds) {
                List<RuleEngine.ModifierState> before = original.getOrDefault(id, List.of());
                List<RuleEngine.ModifierState> after = preview.getOrDefault(id, List.of());
                AttributeSemantic sem = AttributeSemanticRegistry.getInstance().getOrInfer(id);
                String name = AttributeSemanticRegistry.getInstance().getLocalizedName(id);
                if (after.isEmpty()) {
                    if (!before.isEmpty()) {
                        tooltipLines.add("§c× §8" + name);
                    }
                    continue;
                }
                double afterVal = RuleEngine.computeDisplayFinalValue(id, after);
                AttributeOperationMode afterOp = RuleEngine.dominantOperation(after);
                boolean isNew = before.isEmpty();
                double beforeVal = isNew ? 0.0 : RuleEngine.computeDisplayFinalValue(id, before);
                boolean changed = isNew || Math.abs(afterVal - beforeVal) > 0.0001;

                if (sem.playerBaseOffset() != 0.0 && afterOp == AttributeOperationMode.ADDITION) {
                    String baseLine = "§2 " + AttributeSemantic.formatCompact(afterVal) + " " + name;
                    if (changed && !isNew) {
                        double diff = afterVal - beforeVal;
                        String sign = diff > 0 ? "+" : "";
                        boolean good = sem.higherIsBetter() ? diff > 0 : diff < 0;
                        baseLine += (good ? " §a(" : " §c(") + sign + AttributeSemantic.formatCompact(diff) + ")";
                    } else if (isNew) {
                        baseLine += " §a★";
                    }
                    tooltipLines.add(baseLine);
                } else {
                    String formatted = sem.formatValue(afterVal, afterOp, true);
                    boolean positiveEffect = sem.higherIsBetter() ? afterVal >= 0 : afterVal <= 0;
                    String color = positiveEffect ? "§9" : "§c";
                    String line = color + formatted + " " + name;
                    if (isNew) {
                        line += " §a★";
                    } else if (changed) {
                        String oldTxt = sem.formatValue(beforeVal, RuleEngine.dominantOperation(before), true);
                        line += " §7(原 " + oldTxt + ")";
                    }
                    tooltipLines.add(line);
                }
            }
        } else {
            tooltipLines.add("");
            tooltipLines.add("§8当前槽位无属性加成");
        }

        if (durabilityEntry != null && (durabilityEntry.modified() || durabilityEntry.curNum() != durabilityEntry.origNum())) {
            tooltipLines.add("");
            tooltipLines.add("§7最大耐久: §f" + AttributeSemantic.formatCompact(durabilityEntry.origNum())
                    + " §7→ §a" + AttributeSemantic.formatCompact(durabilityEntry.curNum()));
        }

        if (draftSpells != null && (draftSpells.present() || !draftSpells.spells().isEmpty()
                || (origSpells != null && !origSpells.spells().isEmpty()))) {
            tooltipLines.add("");
            int origMax = origSpells != null ? origSpells.maxSpells() : 0;
            String slotInfo = draftSpells.present()
                    ? (origSpells != null && origSpells.present() && origMax != draftSpells.maxSpells()
                    ? " (" + draftSpells.spells().size() + "/" + origMax + "→" + draftSpells.maxSpells() + ")"
                    : " (" + draftSpells.spells().size() + "/" + draftSpells.maxSpells() + ")")
                    : " (已清空)";
            tooltipLines.add("§d✦ 绑定法术" + slotInfo);
            Map<String, SpellEntry> origById = new LinkedHashMap<>();
            if (origSpells != null) {
                for (SpellEntry e : origSpells.spells()) origById.put(e.spellId, e);
            }
            Set<String> keptIds = new LinkedHashSet<>();
            for (SpellEntry sp : draftSpells.spells()) {
                keptIds.add(sp.spellId);
                String name = IronsSpellbooksBridge.getSpellDisplayName(sp.spellId);
                SpellEntry old = origById.get(sp.spellId);
                if (old == null) {
                    tooltipLines.add("§d  " + name + " Lv." + sp.level + " §a★");
                } else if (old.level != sp.level) {
                    tooltipLines.add("§d  " + name + " §7Lv." + old.level + " → §aLv." + sp.level);
                } else {
                    tooltipLines.add("§d  " + name + " Lv." + sp.level);
                }
            }
            if (origSpells != null) {
                for (SpellEntry old : origSpells.spells()) {
                    if (!keptIds.contains(old.spellId)) {
                        tooltipLines.add("§c  × §8" + IronsSpellbooksBridge.getSpellDisplayName(old.spellId) + " Lv." + old.level);
                    }
                }
            }
        }

        if (apoth != null && apoth.supported()) {
            appendApotheosisTooltip(stack, apoth);
        }

        if (!specialNbt.isEmpty()) {
            tooltipLines.add("");
            tooltipLines.add("§d特色属性:");
            for (NbtPreviewEntry entry : specialNbt) {
                if (entry.valueType() == NbtPropertyDef.ValueType.BOOLEAN) {
                    String val = entry.curBool() ? "§a开启" : "§7关闭";
                    tooltipLines.add("§7  " + entry.label() + ": " + val + (entry.modified() ? " §e*" : ""));
                } else {
                    String cur = AttributeSemantic.formatCompact(entry.curNum());
                    if (entry.modified() && Math.abs(entry.curNum() - entry.origNum()) > 0.0001) {
                        tooltipLines.add("§7  " + entry.label() + ": §8" + AttributeSemantic.formatCompact(entry.origNum())
                                + " → §d" + cur);
                    } else {
                        tooltipLines.add("§7  " + entry.label() + ": §f" + cur);
                    }
                }
            }
        }
    }

    private void buildPracticalComparisons(ItemStack stack, List<NbtPreviewEntry> nbtEntries,
                                           List<EnchantmentEntry> origEnchants, @Nullable List<EnchantmentEntry> draftEnchants,
                                           @Nullable SpellContainerState origSpells,
                                           @Nullable SpellContainerState draftSpells,
                                           @Nullable ApotheosisPreview apoth) {
        comparisons.clear();
        List<Comparison> changedList = new ArrayList<>();
        List<Comparison> unchangedList = new ArrayList<>();

        Set<String> ids = new LinkedHashSet<>(original.keySet());
        ids.addAll(preview.keySet());
        LocalPlayer player = Minecraft.getInstance().player;

        if (player != null && (ids.contains(ATTACK_DAMAGE) || ids.contains(ATTACK_SPEED))) {
            double beforeDps = estimateDps(player, original);
            double afterDps = estimateDps(player, preview);
            double afterDmg = estimate(player, Attributes.ATTACK_DAMAGE, preview.getOrDefault(ATTACK_DAMAGE, List.of()));
            int hitsToZombie = Math.max(1, (int) Math.ceil(20.0 / Math.max(0.5, afterDmg)));
            comparisons.add(new Comparison(
                    "DPS", beforeDps, afterDps,
                    AttributeSemantic.formatCompact(beforeDps),
                    AttributeSemantic.formatCompact(afterDps),
                    "≈" + hitsToZombie + "刀",
                    true, null, null, null, null));
        }

        for (String id : ids) {
            List<RuleEngine.ModifierState> before = original.getOrDefault(id, List.of());
            List<RuleEngine.ModifierState> after = preview.getOrDefault(id, List.of());
            AttributeSemantic sem = AttributeSemanticRegistry.getInstance().getOrInfer(id);
            String name = AttributeSemanticRegistry.getInstance().getLocalizedName(id);
            double beforeItem = RuleEngine.computeDisplayFinalValue(id, before);
            double afterItem = RuleEngine.computeDisplayFinalValue(id, after);
            AttributeOperationMode beforeOp = RuleEngine.dominantOperation(before);
            AttributeOperationMode afterOp = RuleEngine.dominantOperation(after);

            Attribute attribute = RuleEngine.resolveAttribute(id);
            Comparison c;
            if (player != null && attribute != null && player.getAttribute(attribute) != null) {
                double beforeChar = estimate(player, attribute, before);
                double afterChar = estimate(player, attribute, after);
                c = new Comparison(name, beforeChar, afterChar,
                        formatCharacterValue(sem, beforeChar, beforeOp),
                        formatCharacterValue(sem, afterChar, afterOp),
                        buildFriendlyHint(id, sem, beforeChar, afterChar),
                        sem.higherIsBetter(), id, sem.category(), null, null);
            } else {
                String bText = before.isEmpty() ? "无" : formatItemValue(sem, beforeItem, beforeOp);
                String aText = after.isEmpty() ? "已移除" : formatItemValue(sem, afterItem, afterOp);
                c = new Comparison(name, beforeItem, afterItem, bText, aText, "", sem.higherIsBetter(),
                        id, sem.category(), null, null);
            }
            if (Math.abs(c.after() - c.before()) > 0.00001 || before.isEmpty() != after.isEmpty()) {
                changedList.add(c);
            } else {
                unchangedList.add(c);
            }
        }

        for (NbtPreviewEntry nbt : nbtEntries) {
            if (!nbt.modified()) continue;
            if (nbt.valueType() == NbtPropertyDef.ValueType.BOOLEAN) {
                if (nbt.origBool() != nbt.curBool()) {
                    changedList.add(new Comparison(
                            nbt.label(), nbt.origBool() ? 1 : 0, nbt.curBool() ? 1 : 0,
                            nbt.origBool() ? "开启" : "关闭", nbt.curBool() ? "开启" : "关闭",
                            "", true, null, null, nbt.adapterId(), nbt.key()));
                }
            } else if (Math.abs(nbt.curNum() - nbt.origNum()) > 0.0001) {
                changedList.add(new Comparison(
                        nbt.label(), nbt.origNum(), nbt.curNum(),
                        AttributeSemantic.formatCompact(nbt.origNum()),
                        AttributeSemantic.formatCompact(nbt.curNum()),
                        "", true, null, null, nbt.adapterId(), nbt.key()));
            }
        }

        if (draftEnchants != null) {
            Map<String, Integer> origMap = EnchantmentRuleData.toLevelMap(origEnchants);
            Set<String> keptIds = new LinkedHashSet<>();
            for (EnchantmentEntry e : draftEnchants) {
                if (e == null || e.enchantmentId == null || e.enchantmentId.isBlank()) continue;
                String lowId = e.enchantmentId.toLowerCase(Locale.ROOT);
                keptIds.add(lowId);
                Integer oldLv = origMap.get(lowId);
                if (oldLv != null && oldLv == e.level) continue;
                EnchantmentInfo info = EnchantmentBridge.getInfo(e.enchantmentId, stack);
                String name = info != null ? info.displayName() : EnchantmentBridge.getDisplayName(e.enchantmentId);
                boolean curse = info != null && info.curse();
                String kindKey = curse ? "curse" : "enchant";
                if (oldLv == null) {
                    changedList.add(new Comparison(name, 0, e.level, "无", "Lv." + e.level, "新增", !curse,
                            null, null, EnchantmentCompatAdapter.ADAPTER_ID, kindKey));
                } else {
                    int diff = e.level - oldLv;
                    changedList.add(new Comparison(name, oldLv, e.level, "Lv." + oldLv, "Lv." + e.level,
                            (diff > 0 ? "+" : "") + diff + "级", !curse,
                            null, null, EnchantmentCompatAdapter.ADAPTER_ID, kindKey));
                }
            }
            if (origEnchants != null) {
                for (EnchantmentEntry old : origEnchants) {
                    if (old == null || old.enchantmentId == null) continue;
                    if (!keptIds.contains(old.enchantmentId.toLowerCase(Locale.ROOT))) {
                        EnchantmentInfo info = EnchantmentBridge.getInfo(old.enchantmentId, stack);
                        String name = info != null ? info.displayName() : EnchantmentBridge.getDisplayName(old.enchantmentId);
                        boolean curse = info != null && info.curse();
                        changedList.add(new Comparison(name, old.level, 0, "Lv." + old.level, "已移除", "移除", !curse,
                                null, null, EnchantmentCompatAdapter.ADAPTER_ID, curse ? "curse" : "enchant"));
                    }
                }
            }
        }

        if (origSpells != null && draftSpells != null) {
            int origMax = origSpells.present() ? origSpells.maxSpells() : 0;
            int nextMax = draftSpells.present() ? draftSpells.maxSpells() : 0;
            if (origMax != nextMax) {
                changedList.add(new Comparison("法术槽位", origMax, nextMax,
                        String.valueOf(origMax), String.valueOf(nextMax), "", true,
                        null, null, IronsSpellbooksCompatAdapter.ADAPTER_ID, IronsSpellbooksCompatAdapter.PROP_MAX_SPELLS));
            }
            int origCnt = origSpells.spells().size();
            int nextCnt = draftSpells.spells().size();
            if (origCnt != nextCnt) {
                changedList.add(new Comparison("绑定法术", origCnt, nextCnt,
                        origCnt + " 个", nextCnt + " 个", "", true, null, null, null, null));
            }
        }

        if (apoth != null && apoth.supported()) {
            if (!apoth.gemItem() && apoth.origSockets() != apoth.curSockets()) {
                int delta = apoth.curSockets() - apoth.origSockets();
                changedList.add(new Comparison("神化基础宝石槽", apoth.origSockets(), apoth.curSockets(),
                        apoth.origSockets() + " 孔", apoth.curSockets() + " 孔",
                        (delta > 0 ? "+" : "") + delta + "孔", true,
                        null, null, ApotheosisCompatAdapter.ADAPTER_ID, ApotheosisCompatAdapter.PROP_SOCKETS));
            }
            if (!apoth.gemItem() && apoth.origEffectiveSockets() != apoth.curEffectiveSockets()
                    && (apoth.origEffectiveSockets() != apoth.origSockets() || apoth.curEffectiveSockets() != apoth.curSockets())) {
                changedList.add(new Comparison("神化实际宝石槽", apoth.origEffectiveSockets(), apoth.curEffectiveSockets(),
                        apoth.origEffectiveSockets() + " 孔", apoth.curEffectiveSockets() + " 孔", "", true,
                        null, null, ApotheosisCompatAdapter.ADAPTER_ID, ApotheosisCompatAdapter.PROP_SOCKETS));
            }
            if (apoth.draftProfile() != null && apoth.origProfile() != null) {
                ApotheosisRuleData o = apoth.origProfile();
                ApotheosisRuleData n = apoth.draftProfile();
                if (!ApotheosisRuleData.normalizeKey(o.rarityId).equals(ApotheosisRuleData.normalizeKey(n.rarityId))) {
                    var oInfo = ApotheosisBridge.getRarityInfo(o.rarityId);
                    var nInfo = ApotheosisBridge.getRarityInfo(n.rarityId);
                    changedList.add(new Comparison(apoth.gemItem() ? "宝石纯度" : "神化稀有度",
                            oInfo != null ? oInfo.ordinal() + 1 : 0, nInfo != null ? nInfo.ordinal() + 1 : 0,
                            ApotheosisBridge.getRarityDisplayName(o.rarityId),
                            ApotheosisBridge.getRarityDisplayName(n.rarityId),
                            "", true, null, null, ApotheosisCompatAdapter.ADAPTER_ID, "rarity"));
                }
                if (!apoth.gemItem()) {
                    int affixDiffs = ApotheosisRuleData.countProfileDiffs(
                            ApotheosisRuleData.forEquipment("", o.affixes, List.of()),
                            ApotheosisRuleData.forEquipment("", n.affixes, List.of()));
                    if (affixDiffs > 0) {
                        changedList.add(new Comparison("神化词条", o.affixes.size(), n.affixes.size(),
                                o.affixes.size() + " 条", n.affixes.size() + " 条", affixDiffs + "处改",
                                true, null, null, ApotheosisCompatAdapter.ADAPTER_ID, "affix"));
                    }
                    int gemDiffs = ApotheosisRuleData.countProfileDiffs(
                            ApotheosisRuleData.forEquipment("", List.of(), o.gems),
                            ApotheosisRuleData.forEquipment("", List.of(), n.gems));
                    if (o.gems.size() != n.gems.size() || gemDiffs > 0) {
                        changedList.add(new Comparison("镶嵌宝石", o.gems.size(), n.gems.size(),
                                o.gems.size() + " 颗", n.gems.size() + " 颗", "",
                                true, null, null, ApotheosisCompatAdapter.ADAPTER_ID, "gem"));
                    }
                } else if (!ApotheosisRuleData.normalizeKey(o.gemItemId).equals(ApotheosisRuleData.normalizeKey(n.gemItemId))) {
                    changedList.add(new Comparison("宝石种类", 0, 1,
                            ApotheosisBridge.getGemDisplayName(o.gemItemId, ""),
                            ApotheosisBridge.getGemDisplayName(n.gemItemId, ""), "已更换",
                            true, null, null, ApotheosisCompatAdapter.ADAPTER_ID, "gem"));
                }
            }
        }

        comparisons.addAll(changedList);
        comparisons.addAll(unchangedList);
    }

    private static String formatItemValue(AttributeSemantic semantic, double value, AttributeOperationMode op) {
        if (semantic.playerBaseOffset() != 0.0 && op == AttributeOperationMode.ADDITION) {
            return AttributeSemantic.formatCompact(value);
        }
        return semantic.formatValue(value, op, false);
    }

    private static String formatCharacterValue(AttributeSemantic sem, double charVal, AttributeOperationMode op) {
        if (sem.percentDisplay() && !"minecraft:generic.movement_speed".equals(sem.attributeId())) {
            return AttributeSemantic.formatCompact(charVal * sem.displayScale()) + "%";
        }
        if ("minecraft:generic.movement_speed".equals(sem.attributeId())) {
            return AttributeSemantic.formatCompact(charVal / 0.1 * 100.0) + "% 移速";
        }
        return AttributeSemantic.formatCompact(charVal);
    }

    private static String buildFriendlyHint(String id, AttributeSemantic sem, double before, double after) {
        double diff = after - before;
        if (Math.abs(diff) < 0.0001) return "";
        if (MAX_HEALTH.equals(id)) {
            double hearts = diff / 2.0;
            return (hearts > 0 ? "+" : "") + AttributeSemantic.formatCompact(hearts) + "心";
        }
        if ("minecraft:generic.movement_speed".equals(id)) {
            double pct = (after / Math.max(0.0001, before) - 1.0) * 100.0;
            return (pct > 0 ? "+" : "") + AttributeSemantic.formatCompact(pct) + "%";
        }
        if (before > 0.0001) {
            double pct = (after / before - 1.0) * 100.0;
            return (pct > 0 ? "+" : "") + AttributeSemantic.formatCompact(pct) + "%";
        }
        return (diff > 0 ? "+" : "") + AttributeSemantic.formatCompact(diff);
    }

    private static double estimateDps(LocalPlayer player, Map<String, List<RuleEngine.ModifierState>> modifiers) {
        return estimate(player, Attributes.ATTACK_DAMAGE, modifiers.getOrDefault(ATTACK_DAMAGE, List.of()))
                * estimate(player, Attributes.ATTACK_SPEED, modifiers.getOrDefault(ATTACK_SPEED, List.of()));
    }

    private static double estimate(LocalPlayer player, Attribute attribute, List<RuleEngine.ModifierState> modifiers) {
        AttributeInstance attributes = new AttributeInstance(attribute, instance -> {});
        attributes.setBaseValue(player.getAttributeBaseValue(attribute));
        for (var modifier : modifiers) {
            if (attributes.getModifier(modifier.uuid) != null) continue;
            attributes.addTransientModifier(new AttributeModifier(
                    modifier.uuid, modifier.name, modifier.amount, modifier.operation.toVanilla()));
        }
        return attributes.getValue();
    }

    private void appendApotheosisTooltip(ItemStack stack, ApotheosisPreview apoth) {
        ApotheosisRuleData orig = apoth.origProfile() != null ? apoth.origProfile() : new ApotheosisRuleData();
        ApotheosisRuleData cur = apoth.draftProfile() != null ? apoth.draftProfile() : orig;

        if (apoth.gemItem()) {
            ItemStack previewGem = ApotheosisBridge.createGemStack(cur.gemItemId, cur.rarityId);
            List<String> gemLines = ApotheosisBridge.getGemTooltipLines(previewGem);
            tooltipLines.add("");
            String rCol = nearestChatColorCode(ApotheosisBridge.getRarityColor(cur.rarityId));
            String rLine = "§7纯度: " + rCol + ApotheosisBridge.getRarityDisplayName(cur.rarityId);
            if (!ApotheosisRuleData.normalizeKey(orig.rarityId).equals(ApotheosisRuleData.normalizeKey(cur.rarityId))) {
                rLine += " §7(原 " + ApotheosisBridge.getRarityDisplayName(orig.rarityId) + ")";
            }
            tooltipLines.add(rLine);
            int maxLines = Math.min(8, gemLines.size());
            for (int i = 0; i < maxLines; i++) {
                tooltipLines.add("§7" + gemLines.get(i));
            }
            return;
        }

        boolean hasAny = apoth.curEffectiveSockets() > 0 || apoth.origEffectiveSockets() > 0
                || !cur.rarityId.isEmpty() || !orig.rarityId.isEmpty()
                || !cur.affixes.isEmpty() || !orig.affixes.isEmpty()
                || !cur.gems.isEmpty() || !orig.gems.isEmpty();
        if (!hasAny) return;

        tooltipLines.add("");
        String rarityText = ApotheosisBridge.getRarityDisplayName(cur.rarityId);
        String rCol = !cur.rarityId.isEmpty() ? nearestChatColorCode(ApotheosisBridge.getRarityColor(cur.rarityId)) : "§7";
        boolean rarityChanged = !ApotheosisRuleData.normalizeKey(orig.rarityId).equals(ApotheosisRuleData.normalizeKey(cur.rarityId));
        if (!cur.rarityId.isEmpty() || rarityChanged) {
            String header = "§6◆ 神化 · " + rCol + rarityText;
            if (rarityChanged) {
                header += " §7(原 " + ApotheosisBridge.getRarityDisplayName(orig.rarityId) + ")";
            }
            tooltipLines.add(header);
        } else {
            tooltipLines.add("§6◆ 神化属性");
        }

        // Affix preview lines
        Map<String, Float> origAffixMap = ApotheosisRuleData.toAffixMap(orig.affixes);
        Set<String> keptAffixes = new LinkedHashSet<>();
        for (AffixEntry e : cur.affixes) {
            if (e == null || e.affixId == null || e.affixId.isBlank()) continue;
            String low = e.affixId.toLowerCase(Locale.ROOT);
            keptAffixes.add(low);
            String desc = ApotheosisBridge.getAffixEffectDescription(stack, cur.rarityId, e.affixId, e.level);
            int pct = ApotheosisRuleData.levelToPercent(e.level);
            Float oldLv = origAffixMap.get(low);
            if (oldLv == null) {
                tooltipLines.add("§e  • " + desc + " §7[" + pct + "%] §a★");
            } else if (Math.abs(oldLv - e.level) > 0.0005f) {
                int oldPct = ApotheosisRuleData.levelToPercent(oldLv);
                tooltipLines.add("§e  • " + desc + " §8" + oldPct + "%→" + (pct > oldPct ? "§a" : "§c") + pct + "%");
            } else {
                tooltipLines.add("§e  • " + desc + " §8[" + pct + "%]");
            }
        }
        for (AffixEntry old : orig.affixes) {
            if (old == null || old.affixId == null) continue;
            if (!keptAffixes.contains(old.affixId.toLowerCase(Locale.ROOT))) {
                String desc = ApotheosisBridge.getAffixEffectDescription(stack, orig.rarityId, old.affixId, old.level);
                tooltipLines.add("§c  × §8" + desc);
            }
        }

        // Socket & Gem preview lines
        int curSockets = Math.max(0, apoth.curEffectiveSockets());
        int origSockets = Math.max(0, apoth.origEffectiveSockets());
        if (curSockets > 0 || origSockets > 0 || !cur.gems.isEmpty()) {
            String sockTitle = "§7  宝石槽: §f" + cur.gems.size() + "/" + curSockets;
            if (origSockets != curSockets) {
                sockTitle += " §8(原 " + origSockets + " 孔)";
            }
            tooltipLines.add(sockTitle);
            for (int i = 0; i < cur.gems.size(); i++) {
                GemSlotEntry g = cur.gems.get(i);
                ItemStack gemStack = ApotheosisBridge.materializeGemStack(g);
                String gCol = nearestChatColorCode(ApotheosisBridge.getRarityColor(g.rarityId));
                String gName = ApotheosisBridge.getGemDisplayName(g.gemId, g.rarityId);
                String bonus = ApotheosisBridge.getGemBonusDescription(stack, gemStack);
                tooltipLines.add(gCol + "  ◆ " + gName + (bonus.isEmpty() ? "" : " §7(" + bonus + ")"));
            }
            int empty = apoth.emptyEffectiveSockets(cur.gems.size());
            if (empty > 0) {
                tooltipLines.add("§8  ◇ 空插槽 ×" + empty);
            }
        }
    }

    private static String nearestChatColorCode(int argb) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        ChatFormatting best = ChatFormatting.WHITE;
        int bestDist = Integer.MAX_VALUE;
        for (ChatFormatting cf : ChatFormatting.values()) {
            if (!cf.isColor() || cf.getColor() == null) continue;
            int cr = (cf.getColor() >> 16) & 0xFF;
            int cg = (cf.getColor() >> 8) & 0xFF;
            int cb = cf.getColor() & 0xFF;
            int d = (r - cr) * (r - cr) + (g - cg) * (g - cg) + (b - cb) * (b - cb);
            if (d < bestDist) {
                bestDist = d;
                best = cf;
            }
        }
        return "§" + best.getChar();
    }

    private List<String> describeData(ItemStack stack, int width,
                                      List<EnchantmentEntry> origEnchants, @Nullable List<EnchantmentEntry> draftEnchants,
                                      @Nullable ApotheosisPreview apoth,
                                      boolean draft) {
        List<String> lines = new ArrayList<>();
        lines.add(draft ? "未保存的修饰器" : "当前生效修饰器");
        if (preview.isEmpty()) lines.add("当前位置没有属性修饰器");
        preview.forEach((id, modifiers) -> {
            lines.addAll(VaeDrawHelper.wrap(id, width));
            for (var modifier : modifiers) {
                lines.addAll(VaeDrawHelper.wrap("  " + AttributeSemantic.formatCompact(modifier.amount)
                        + " · " + modifier.operation.getFriendlyLabel(), width));
                lines.addAll(VaeDrawHelper.wrap("  " + modifier.uuid, width));
            }
        });
        if (draftEnchants != null && EnchantmentRuleData.countDiffs(origEnchants, draftEnchants) > 0) {
            lines.add("");
            lines.add("待写入附魔 (" + draftEnchants.size() + ")");
            if (draftEnchants.isEmpty()) {
                lines.add("  清空全部附魔");
            } else {
                for (EnchantmentEntry e : draftEnchants) {
                    lines.addAll(VaeDrawHelper.wrap("  " + e.enchantmentId + " Lv." + e.level, width));
                }
            }
        }
        if (apoth != null && apoth.supported()) {
            boolean hasApothChange = apoth.socketsModified()
                    || (apoth.draftProfile() != null
                    && ApotheosisRuleData.countProfileDiffs(apoth.origProfile(), apoth.draftProfile()) > 0);
            if (hasApothChange) {
                lines.add("");
                lines.add("待写入神化配置");
                if (!apoth.gemItem()) {
                    lines.add("  base sockets: " + apoth.origSockets() + " -> " + apoth.curSockets());
                    if (apoth.origEffectiveSockets() != apoth.origSockets() || apoth.curEffectiveSockets() != apoth.curSockets()) {
                        lines.add("  effective sockets: " + apoth.origEffectiveSockets() + " -> " + apoth.curEffectiveSockets());
                    }
                }
                if (apoth.draftProfile() != null) {
                    ApotheosisRuleData p = apoth.draftProfile();
                    if (apoth.gemItem()) {
                        lines.addAll(VaeDrawHelper.wrap("  gem: " + p.gemItemId + " (" + p.rarityId + ")", width));
                    } else {
                        lines.addAll(VaeDrawHelper.wrap("  rarity: " + (p.rarityId.isEmpty() ? "<清空>" : p.rarityId), width));
                        for (AffixEntry a : p.affixes) {
                            lines.addAll(VaeDrawHelper.wrap("  affix: " + a.affixId + " = "
                                    + ApotheosisRuleData.levelToPercent(a.level) + "%", width));
                        }
                        for (GemSlotEntry g : p.gems) {
                            lines.addAll(VaeDrawHelper.wrap("  gem: " + g.gemId + " @ " + g.rarityId, width));
                        }
                    }
                }
            }
        }
        lines.add("");
        lines.add("当前物品 SNBT");
        lines.addAll(VaeDrawHelper.wrap(stack.hasTag() ? stack.getTag().toString() : "此物品没有 NBT", width));
        return lines;
    }

    private void renderData(ScaledVaeScreen screen, GuiGraphics gg, int x, int y, int w, int h, int mx, int my) {
        VaeDrawHelper.drawRecessedWell(gg, x, y, w, h, VaeTheme.BG_INPUT, false);
        int innerX = x + 3;
        int innerY = y + 3;
        int innerW = w - 6;
        int innerH = h - 6;
        if (innerW <= 8 || innerH <= 8) return;
        int pitch = 13;
        int visible = Math.max(1, innerH / pitch);
        offsets[tab] = Mth.clamp(offsets[tab], 0, Math.max(0, data.size() - visible));
        screen.enableScaledScissor(gg, innerX, innerY, innerX + innerW, innerY + innerH);
        for (int i = offsets[tab]; i < data.size() && i - offsets[tab] < visible; i++) {
            VaeDrawHelper.drawText(gg, data.get(i), innerX + 2, innerY + (i - offsets[tab]) * pitch, VaeTheme.TEXT_SECONDARY);
        }
        screen.disableScaledScissor(gg);
        scrollbar.draw(gg, innerX + innerW - VaeScrollbar.BAR_WIDTH, innerY, innerH, offsets[tab], visible, data.size(), mx, my);
    }

    private record Comparison(String label, double before, double after,
                              String beforeText, String afterText, String hint, boolean higherIsBetter,
                              String attrId, AttributeCategory category, String adapterId, String nbtKey) {
    }
}
