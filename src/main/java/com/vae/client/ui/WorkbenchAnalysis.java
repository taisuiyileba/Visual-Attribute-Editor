package com.vae.client.ui;

import com.vae.compat.NbtPropertyDef;
import com.vae.compat.VanillaNbtCompatAdapter;
import com.vae.compat.irons.IronsSpellbooksBridge;
import com.vae.compat.irons.IronsSpellbooksBridge.SpellContainerState;
import com.vae.compat.irons.IronsSpellbooksCompatAdapter;
import com.vae.compat.irons.SpellBindingRuleData.SpellEntry;
import com.vae.engine.InstanceNbtEditor;
import com.vae.engine.ItemClassifier;
import com.vae.engine.RuleEngine;
import com.vae.model.AttributeOperationMode;
import com.vae.model.AttributeRuleEntry;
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

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Right-hand live preview & impact sandbox:
 * - Tab 0: 1:1 simulated in-game Minecraft Tooltip (reflects unsaved draft attributes & NBT changes)
 * - Tab 1: Practical combat / character impact comparisons with beginner-friendly plain-text hints
 * - Tab 2 (Advanced Mode only): Raw modifier UUIDs & SNBT inspector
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

    private final int[] offsets = new int[3];
    private final VaeScrollbar scrollbar = new VaeScrollbar();
    private int tab;
    private boolean stale = true;
    private Map<String, List<RuleEngine.ModifierState>> original = Map.of();
    private Map<String, List<RuleEngine.ModifierState>> preview = Map.of();
    private final List<String> tooltipLines = new ArrayList<>();
    private final List<Comparison> comparisons = new ArrayList<>();
    private List<String> data = List.of();
    private int dataWidth;

    int tab() {
        return tab;
    }

    void selectTab(int tab) {
        this.tab = Mth.clamp(tab, 0, 2);
    }

    void ensureTabForMode(boolean advancedMode) {
        if (!advancedMode && tab == 2) {
            tab = 0;
        }
    }

    void scroll(int shift) {
        offsets[tab] = Math.max(0, offsets[tab] + shift);
    }

    boolean mouseClicked(double mx, double my, int button) {
        return scrollbar.mouseClicked(mx, my, button, s -> offsets[tab] = s);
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
                List<NbtPreviewEntry> nbtEntries,
                @Nullable SpellContainerState origSpells, @Nullable SpellContainerState draftSpells,
                boolean draft, List<String> tip) {
        if (h <= 0) return;
        if (stale) {
            refresh(stack, slot, itemId, instance, candidate, nbtEntries, origSpells, draftSpells, draft);
            dataWidth = 0;
            stale = false;
        }

        screen.enableScaledScissor(gg, x, y, x + w, y + h);
        if (tab == 0) {
            renderGameTooltipPreview(gg, x, y, w, h, mx, my, stack, slot, instance, draftSpells, tip);
        } else if (tab == 1) {
            renderComparisons(gg, x, y, w, h, mx, my, comparisons);
        } else {
            if (dataWidth != w) {
                data = describeData(stack, w - 12, draft);
                dataWidth = w;
            }
            renderData(gg, x, y, w, h, mx, my);
        }
        screen.disableScaledScissor(gg);
    }

    private void refresh(ItemStack stack, SlotTarget slot, String itemId, boolean instance,
                         Supplier<List<AttributeRuleEntry>> candidate,
                         List<NbtPreviewEntry> nbtEntries,
                         @Nullable SpellContainerState origSpells, @Nullable SpellContainerState draftSpells,
                         boolean draft) {
        RuleEngine engine = RuleEngine.getInstance();
        original = engine.getBaselineModifiers(stack, slot);
        if (!draft) {
            preview = InstanceNbtEditor.isInstanceLocked(stack) ? original : engine.inspectWithTrace(stack, slot).finalModifiers;
        } else if (instance) {
            List<RuleEngine.CompiledStep> steps = candidate.get().stream()
                    .map(entry -> new RuleEngine.CompiledStep("单件定制", false, entry)).toList();
            preview = RuleEngine.evaluatePure(itemId, slot, original, steps).finalModifiers;
        } else {
            preview = engine.previewWithCustomEntries(stack, slot, candidate.get()).finalModifiers;
        }

        buildTooltipPreview(stack, slot, nbtEntries, origSpells, draftSpells, draft);
        buildPracticalComparisons(nbtEntries, origSpells, draftSpells);
    }

    private void buildTooltipPreview(ItemStack stack, SlotTarget slot, List<NbtPreviewEntry> nbtEntries,
                                     @Nullable SpellContainerState origSpells, @Nullable SpellContainerState draftSpells,
                                     boolean draft) {
        tooltipLines.clear();
        ChatFormatting rarityColor = stack.getRarity().color;
        String rarityCode = rarityColor != null ? "§" + rarityColor.getChar() : "§f";
        tooltipLines.add(rarityCode + stack.getHoverName().getString() + (draft ? " §6●" : ""));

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
            tooltipLines.add("§8—");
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
                    : " (×)";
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

    private void buildPracticalComparisons(List<NbtPreviewEntry> nbtEntries,
                                           @Nullable SpellContainerState origSpells,
                                           @Nullable SpellContainerState draftSpells) {
        comparisons.clear();
        Set<String> ids = new LinkedHashSet<>(original.keySet());
        ids.addAll(preview.keySet());
        LocalPlayer player = Minecraft.getInstance().player;

        if (player != null && (ids.contains(ATTACK_DAMAGE) || ids.contains(ATTACK_SPEED))) {
            double beforeDps = estimateDps(player, original);
            double afterDps = estimateDps(player, preview);
            double afterDmg = estimate(player, Attributes.ATTACK_DAMAGE, preview.getOrDefault(ATTACK_DAMAGE, List.of()));
            int hitsToZombie = Math.max(1, (int) Math.ceil(20.0 / Math.max(0.5, afterDmg)));
            comparisons.add(new Comparison(
                    "DPS",
                    beforeDps, afterDps,
                    AttributeSemantic.formatCompact(beforeDps),
                    AttributeSemantic.formatCompact(afterDps),
                    "≈" + hitsToZombie + "刀",
                    true, null, null, null, null
            ));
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
            if (player != null && attribute != null && player.getAttribute(attribute) != null) {
                double beforeChar = estimate(player, attribute, before);
                double afterChar = estimate(player, attribute, after);
                String bText = formatCharacterValue(sem, beforeChar, beforeOp);
                String aText = formatCharacterValue(sem, afterChar, afterOp);
                String hint = buildFriendlyHint(id, sem, beforeChar, afterChar);
                comparisons.add(new Comparison(name, beforeChar, afterChar, bText, aText, hint, sem.higherIsBetter(),
                        id, sem.category(), null, null));
            } else {
                String bText = before.isEmpty() ? "—" : formatItemValue(sem, beforeItem, beforeOp);
                String aText = after.isEmpty() ? "×" : formatItemValue(sem, afterItem, afterOp);
                comparisons.add(new Comparison(name, beforeItem, afterItem, bText, aText, "", sem.higherIsBetter(),
                        id, sem.category(), null, null));
            }
        }

        for (NbtPreviewEntry nbt : nbtEntries) {
            if (!nbt.modified()) continue;
            if (nbt.valueType() == NbtPropertyDef.ValueType.BOOLEAN) {
                if (nbt.origBool() != nbt.curBool()) {
                    comparisons.add(new Comparison(
                            nbt.label(),
                            nbt.origBool() ? 1 : 0,
                            nbt.curBool() ? 1 : 0,
                            nbt.origBool() ? "ON" : "OFF",
                            nbt.curBool() ? "ON" : "OFF",
                            "",
                            true, null, null, nbt.adapterId(), nbt.key()
                    ));
                }
            } else if (Math.abs(nbt.curNum() - nbt.origNum()) > 0.0001) {
                comparisons.add(new Comparison(
                        nbt.label(),
                        nbt.origNum(), nbt.curNum(),
                        AttributeSemantic.formatCompact(nbt.origNum()),
                        AttributeSemantic.formatCompact(nbt.curNum()),
                        "",
                        true, null, null, nbt.adapterId(), nbt.key()
                ));
            }
        }

        if (origSpells != null && draftSpells != null) {
            int origMax = origSpells.present() ? origSpells.maxSpells() : 0;
            int nextMax = draftSpells.present() ? draftSpells.maxSpells() : 0;
            if (origMax != nextMax) {
                comparisons.add(new Comparison(
                        "法术槽位",
                        origMax, nextMax,
                        String.valueOf(origMax), String.valueOf(nextMax),
                        "",
                        true, null, null, IronsSpellbooksCompatAdapter.ADAPTER_ID, IronsSpellbooksCompatAdapter.PROP_MAX_SPELLS
                ));
            }
            int origCnt = origSpells.spells().size();
            int nextCnt = draftSpells.spells().size();
            if (origCnt != nextCnt) {
                comparisons.add(new Comparison(
                        "绑定法术",
                        origCnt, nextCnt,
                        String.valueOf(origCnt), String.valueOf(nextCnt),
                        "",
                        true, null, null, null, null
                ));
            }
        }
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
            return AttributeSemantic.formatCompact(charVal / 0.1 * 100.0) + "% 跑速";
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
            String sign = pct > 0 ? "+" : "";
            return sign + AttributeSemantic.formatCompact(pct) + "%";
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

    private void renderGameTooltipPreview(GuiGraphics gg, int x, int y, int w, int h, int mx, int my,
                                          ItemStack stack, SlotTarget slot, boolean instance,
                                          @Nullable SpellContainerState draftSpells, List<String> tip) {
        int cardW = w - VaeScrollbar.BAR_WIDTH - 3;
        List<String> wrapped = new ArrayList<>();
        for (String line : tooltipLines) {
            if (line.isEmpty()) wrapped.add("");
            else wrapped.addAll(VaeDrawHelper.wrap(line, Math.max(40, cardW - 14)));
        }
        int lineH = 12;
        int footerH = 18;
        int tipAreaH = Math.max(48, h - footerH - 4);
        int visibleLines = Math.max(1, (tipAreaH - 12) / lineH);
        offsets[0] = Mth.clamp(offsets[0], 0, Math.max(0, wrapped.size() - visibleLines));

        int boxH = Math.min(tipAreaH, Math.max(36, Math.min(wrapped.size(), visibleLines) * lineH + 14));
        VaeDrawHelper.drawMcTooltipBox(gg, x, y, cardW, boxH);
        int ly = y + 7;
        for (int i = offsets[0]; i < wrapped.size() && (i - offsets[0]) < visibleLines; i++) {
            String l = wrapped.get(i);
            if (!l.isEmpty()) {
                VaeDrawHelper.drawText(gg, l, x + 7, ly, VaeTheme.TEXT_PRIMARY);
            }
            ly += lineH;
        }
        scrollbar.draw(gg, x + w - VaeScrollbar.BAR_WIDTH, y + 2, boxH - 4, offsets[0], visibleLines, wrapped.size(), mx, my);

        int badgeY = y + boxH + 5;
        if (badgeY + 12 <= y + h) {
            int bx = x;
            int maxX = x + cardW;
            VaeIcon scopeIcon = instance ? VaeIcon.CUBE : VaeIcon.GLOBE;
            String scopeLabel = instance ? "单件" : "全服";
            int scopeColor = instance ? VaeTheme.ACCENT_PURPLE : VaeTheme.ACCENT_BLUE;
            int sw = VaeDrawHelper.drawIconTextBadge(gg, bx, badgeY, scopeIcon, scopeLabel, scopeColor);
            if (VaeDrawHelper.hit(mx, my, bx, badgeY, sw, 12) && tip.isEmpty()) {
                tip.add(instance ? "单件定制：仅修改当前这件物品，保留原始快照" : "全局规则：对全服所有同类物品生效且可随时撤销");
            }
            bx += sw + 4;

            boolean validSlot = ItemClassifier.isSlotNaturallyValid(stack, slot);
            if (!validSlot) {
                int ww = VaeDrawHelper.drawIconTextBadge(gg, bx, badgeY, VaeIcon.WARNING, "非默认槽", VaeTheme.ACCENT_GOLD);
                if (VaeDrawHelper.hit(mx, my, bx, badgeY, ww, 12) && tip.isEmpty()) {
                    tip.add("此物品通常无法装备在「" + slot.getDisplayName() + "」");
                }
                bx += ww + 4;
            }

            boolean hasNonInnateSpells = draftSpells != null && draftSpells.present() && !draftSpells.spells().isEmpty()
                    && !IronsSpellbooksBridge.isInnateSpellItem(stack.getItem());
            if (hasNonInnateSpells && bx + 24 <= maxX) {
                int spw = VaeDrawHelper.drawIconTextBadge(gg, bx, badgeY, VaeIcon.LINK,
                        String.valueOf(draftSpells.spells().size()), VaeTheme.ACCENT_PURPLE);
                if (VaeDrawHelper.hit(mx, my, bx, badgeY, spw, 12) && tip.isEmpty()) {
                    tip.add("已绑定 " + draftSpells.spells().size() + " 个铁魔法法术（手持/穿戴可施放）");
                }
            }
        }
    }

    private List<String> describeData(ItemStack stack, int width, boolean draft) {
        List<String> lines = new ArrayList<>();
        lines.add(draft ? "草稿修饰器" : "当前修饰器");
        if (preview.isEmpty()) lines.add("当前槽位没有修饰器");
        preview.forEach((id, modifiers) -> {
            lines.addAll(VaeDrawHelper.wrap(id, width));
            for (var modifier : modifiers) {
                lines.addAll(VaeDrawHelper.wrap("  " + AttributeSemantic.formatCompact(modifier.amount)
                        + " · " + modifier.operation.getFriendlyLabel(), width));
                lines.addAll(VaeDrawHelper.wrap("  " + modifier.uuid, width));
            }
        });
        lines.add("");
        lines.add("当前物品 SNBT");
        lines.addAll(VaeDrawHelper.wrap(stack.hasTag() ? stack.getTag().toString() : "此物品没有 NBT", width));
        return lines;
    }

    private void renderComparisons(GuiGraphics gg, int x, int y, int w, int h, int mx, int my, List<Comparison> rows) {
        if (rows.isEmpty()) {
            scrollbar.reset();
            VaeDrawHelper.drawText(gg, "—", x + 4, y + 4, VaeTheme.TEXT_MUTED);
            return;
        }
        int pitch = 36;
        int visible = Math.max(1, h / pitch);
        offsets[tab] = Mth.clamp(offsets[tab], 0, Math.max(0, rows.size() - visible));
        for (int i = offsets[tab]; i < rows.size(); i++) {
            int top = y + (i - offsets[tab]) * pitch;
            if (top >= y + h) break;
            Comparison row = rows.get(i);
            int cardW = w - VaeScrollbar.BAR_WIDTH - 3;
            VaeDrawHelper.drawBox(gg, x, top, cardW, pitch - 3, VaeTheme.BG_CARD, VaeTheme.BORDER_SUBTLE);
            boolean hasIcon = false;
            if (row.attrId() != null) {
                hasIcon = VaeAttributeIcons.drawAttributeIcon(gg, row.attrId(), x + 5, top + 3, 10);
            } else if (row.adapterId() != null) {
                hasIcon = VaeAttributeIcons.drawNbtIcon(gg, row.adapterId(), row.nbtKey(), x + 5, top + 3, 10);
            } else if ("绑定法术".equals(row.label())) {
                VaeIcon.LINK.draw(gg, x + 5, top + 3, 10, VaeTheme.ACCENT_PURPLE);
                hasIcon = true;
            } else if ("DPS".equals(row.label())) {
                VaeIcon.BOLT.draw(gg, x + 5, top + 3, 10, VaeTheme.ACCENT_GOLD);
                hasIcon = true;
            }
            double change = row.after() - row.before();
            boolean unchanged = Math.abs(change) < 0.00001;
            boolean improved = row.higherIsBetter() ? change > 0 : change < 0;
            int color = unchanged ? VaeTheme.TEXT_SECONDARY : improved ? VaeTheme.ACCENT_GREEN : VaeTheme.ACCENT_RED;

            int rightX = x + cardW - 5;
            if (!unchanged) {
                rightX -= 10;
                (change > 0 ? VaeIcon.ARROW_UP : VaeIcon.ARROW_DOWN).draw(gg, rightX, top + 4, 9, color);
                rightX -= 3;
            }
            if (!row.hint().isBlank()) {
                int hw = VaeDrawHelper.textWidth(row.hint());
                if (rightX - hw > x + 46) {
                    rightX -= hw;
                    VaeDrawHelper.drawText(gg, row.hint(), rightX, top + 4, unchanged ? VaeTheme.TEXT_MUTED : color);
                    rightX -= 4;
                }
            }
            int labelX = hasIcon ? x + 18 : x + 6;
            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(row.label(), Math.max(20, rightX - labelX)), labelX, top + 4, VaeTheme.TEXT_PRIMARY);

            VaeDrawHelper.drawText(gg, VaeDrawHelper.trim(row.beforeText() + " → " + row.afterText(), cardW - 12),
                    x + 6, top + 15, color);

            gg.fill(x + 6, top + 27, x + cardW - 6, top + 28, VaeTheme.BORDER_DEFAULT);
            double scale = Math.max(Math.abs(row.before()), Math.abs(row.after()));
            if (Double.isFinite(scale) && scale > 0) {
                int chartW = cardW - 12;
                gg.fill(x + 6, top + 26, x + 6 + (int) Math.round(Math.abs(row.before()) / scale * chartW), top + 27, VaeTheme.TEXT_MUTED);
                gg.fill(x + 6, top + 28, x + 6 + (int) Math.round(Math.abs(row.after()) / scale * chartW), top + 29, color);
            }
        }
        scrollbar.draw(gg, x + w - VaeScrollbar.BAR_WIDTH, y, h, offsets[tab], visible, rows.size(), mx, my);
    }

    private void renderData(GuiGraphics gg, int x, int y, int w, int h, int mx, int my) {
        int pitch = 13;
        int visible = Math.max(1, h / pitch);
        offsets[tab] = Mth.clamp(offsets[tab], 0, Math.max(0, data.size() - visible));
        VaeDrawHelper.drawBox(gg, x, y, w - VaeScrollbar.BAR_WIDTH - 3, h, VaeTheme.BG_INPUT, VaeTheme.BORDER_SUBTLE);
        for (int i = offsets[tab]; i < data.size() && i - offsets[tab] < visible; i++) {
            VaeDrawHelper.drawText(gg, data.get(i), x + 4, y + 3 + (i - offsets[tab]) * pitch, VaeTheme.TEXT_SECONDARY);
        }
        scrollbar.draw(gg, x + w - VaeScrollbar.BAR_WIDTH, y, h, offsets[tab], visible, data.size(), mx, my);
    }

    private record Comparison(String label, double before, double after,
                              String beforeText, String afterText, String hint, boolean higherIsBetter,
                              String attrId, AttributeCategory category, String adapterId, String nbtKey) {
    }
}
