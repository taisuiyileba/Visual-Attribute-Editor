package com.vae.compat.irons;

import com.vae.compat.INbtCompatAdapter;
import com.vae.compat.NbtPropertyDef;
import com.vae.compat.irons.IronsSpellbooksBridge.SpellContainerState;
import com.vae.compat.irons.SpellBindingRuleData.SpellEntry;
import com.vae.model.NbtPropertyRule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Full-featured Iron's Spells 'n Spellbooks (1.20.1) compatibility adapter.
 * - Supports BOTH modern ("irons_spellbooks:spell_container") and legacy ("ISB_Spells") formats via IronsSpellbooksBridge.
 * - Allows modifying, adding, replacing, or removing bound spells on ANY item (spellbooks, scrolls,
 *   staves, swords, armor, curios, or modded weapons) in both Single-Instance and Global/Batch modes.
 * - Provides 100% lossless snapshot & rollback via NbtEditHistory.
 */
public final class IronsSpellbooksCompatAdapter implements INbtCompatAdapter {
    public static final String ADAPTER_ID = "irons_spellbooks";
    public static final String TAG_ISB_SPELLS = IronsSpellbooksBridge.TAG_LEGACY;

    public static final String PROP_SPELL_BINDINGS = "spell_bindings";
    public static final String PROP_MAX_SPELLS = "max_spells";
    public static final String PROP_SPELL_LEVEL_BOOST = "spell_level_boost";
    public static final String PROP_MUST_EQUIP = "must_equip";

    private static final int BADGE_COLOR = 0xFFA371F7;

    private static final List<NbtPropertyDef> SCALAR_DEFS = List.of(
            new NbtPropertyDef(
                    ADAPTER_ID, PROP_MAX_SPELLS, "最大法术槽位数",
                    "【铁魔法】修改法术书或施法容器可装填的最大法术数量（建议 1~15，过多可能超出界面槽位）。",
                    NbtPropertyDef.ValueType.INT, 1, 15, 1,
                    "铁魔法", BADGE_COLOR, true,
                    List.of("法术槽", "槽位", "格子", "技能格", "法术书", "maxspells", "slots")
            ),
            new NbtPropertyDef(
                    ADAPTER_ID, PROP_SPELL_LEVEL_BOOST, "已装填法术等级+",
                    "【铁魔法】将物品内当前已绑定的所有法术统一提升（或降低）指定等级。",
                    NbtPropertyDef.ValueType.INT, -5, 10, 1,
                    "铁魔法", BADGE_COLOR, false,
                    List.of("法术等级", "技能等级", "升阶", "level")
            ),
            new NbtPropertyDef(
                    ADAPTER_ID, PROP_MUST_EQUIP, "需佩戴才可施法",
                    "【铁魔法】控制该法术容器是否必须穿戴在护甲/饰品栏才可施法（武器建议关闭以便手持施法）。",
                    NbtPropertyDef.ValueType.BOOLEAN, 0, 1, 1,
                    "铁魔法", BADGE_COLOR, false,
                    List.of("佩戴", "装备要求", "mustequip")
            )
    );

    private static final NbtPropertyDef DEF_SPELL_BINDINGS = new NbtPropertyDef(
            ADAPTER_ID, PROP_SPELL_BINDINGS, "铁魔法 · 绑定法术",
            "【铁魔法】直接修改、新增、替换或移除物品绑定的铁魔法法术（支持任意武器、护甲、饰品与法术书）。",
            NbtPropertyDef.ValueType.INT, 0, 15, 1,
            "铁魔法法术", BADGE_COLOR, false,
            List.of("法术", "绑定法术", "灌注", "技能", "魔法", "铁魔法", "spell", "imbue")
    );

    @Override
    public String getAdapterId() {
        return ADAPTER_ID;
    }

    @Override
    public String getDisplayName() {
        return "铁魔法 · 绑定法术与法术书";
    }

    @Override
    public boolean isAvailable() {
        return IronsSpellbooksBridge.isLoaded();
    }

    /** Used by ItemClassifier to populate the "特色" category with innate Iron's Spells spell items. */
    @Override
    public boolean supportsItem(Item item) {
        return IronsSpellbooksBridge.isInnateSpellItem(item);
    }

    /** Any non-empty stack can have Iron's Spells bound to it when the mod is loaded! */
    @Override
    public boolean supportsStack(ItemStack stack) {
        return !stack.isEmpty() && isAvailable();
    }

    /**
     * In the main workbench, Iron's Spells now has its own dedicated visual Spell Editor section
     * (handling maxSpells, spellWheel, mustEquip, and individual bound spells directly), so we
     * don't duplicate those rows in the generic scalar NBT list. Batch rules & legacy JSON rules
     * still resolve all defs via findPropertyDef(...).
     */
    @Override
    public List<NbtPropertyDef> getPropertiesFor(ItemStack stack) {
        return List.of();
    }

    @Override
    @Nullable
    public NbtPropertyDef findPropertyDef(String propertyKey) {
        if (PROP_SPELL_BINDINGS.equals(propertyKey)) return DEF_SPELL_BINDINGS;
        for (NbtPropertyDef def : SCALAR_DEFS) {
            if (def.key().equals(propertyKey)) return def;
        }
        return null;
    }

    @Override
    public double readNumeric(ItemStack stack, String propertyKey) {
        if (PROP_MAX_SPELLS.equals(propertyKey)) {
            return IronsSpellbooksBridge.readContainer(stack).maxSpells();
        }
        return 0;
    }

    @Override
    public boolean readBoolean(ItemStack stack, String propertyKey) {
        SpellContainerState state = IronsSpellbooksBridge.readContainer(stack);
        if (PROP_MUST_EQUIP.equals(propertyKey)) {
            return state.mustEquip();
        }
        return false;
    }

    @Override
    public boolean applyRule(ItemStack stack, NbtPropertyRule rule) {
        if (stack == null || stack.isEmpty() || rule == null || rule.propertyKey == null) return false;
        if (PROP_SPELL_BINDINGS.equals(rule.propertyKey)) {
            return applySpellBindingRule(stack, rule);
        }

        // Legacy & batch scalar rules only touch items that are innate spell containers or already have a container
        if (!IronsSpellbooksBridge.hasContainerOrInnate(stack)) return false;
        SpellContainerState cur = IronsSpellbooksBridge.readContainer(stack);
        List<SpellEntry> spells = new ArrayList<>();
        for (SpellEntry e : cur.spells()) spells.add(e.copy());

        switch (rule.propertyKey) {
            case PROP_MAX_SPELLS -> {
                double requested = switch (rule.mode) {
                    case "SCALE" -> cur.maxSpells() * rule.numericValue;
                    case "ADD" -> cur.maxSpells() + rule.numericValue;
                    default -> rule.numericValue;
                };
                int target = (int) Math.max(1, Math.min(20, Math.round(requested)));
                if (target < spells.size()) return false;
                if (target == cur.maxSpells() && cur.present()) return true;
                return IronsSpellbooksBridge.writeContainer(stack,
                        new SpellContainerState(true, target, cur.spellWheel(), cur.mustEquip(), cur.improved(), spells));
            }
            case PROP_SPELL_LEVEL_BOOST -> {
                int delta = (int) Math.round(rule.numericValue);
                if (delta == 0 || spells.isEmpty()) return true;
                for (SpellEntry e : spells) {
                    e.level = Math.max(1, Math.min(50, e.level + delta));
                }
                return IronsSpellbooksBridge.writeContainer(stack,
                        new SpellContainerState(true, cur.maxSpells(), cur.spellWheel(), cur.mustEquip(), cur.improved(), spells));
            }
            case PROP_MUST_EQUIP -> {
                if (cur.mustEquip() == rule.boolValue && cur.present()) return true;
                return IronsSpellbooksBridge.writeContainer(stack,
                        new SpellContainerState(true, cur.maxSpells(), cur.spellWheel(), rule.boolValue, cur.improved(), spells));
            }
            default -> {
                return false;
            }
        }
    }

    private boolean applySpellBindingRule(ItemStack stack, NbtPropertyRule rule) {
        SpellBindingRuleData data = SpellBindingRuleData.fromJson(rule.stringValue);
        if (data == null || data.op == null) return false;

        SpellContainerState cur = IronsSpellbooksBridge.readContainer(stack);
        boolean innate = IronsSpellbooksBridge.isInnateSpellItem(stack.getItem());
        boolean scroll = IronsSpellbooksBridge.isScrollItem(stack);

        switch (data.op) {
            case SpellBindingRuleData.MODE_SET_CONTAINER -> {
                if (data.clearContainer || (!innate && (data.spells == null || data.spells.isEmpty()))) {
                    return IronsSpellbooksBridge.writeContainer(stack,
                            new SpellContainerState(false, 1, false, false, false, List.of()));
                }
                List<SpellEntry> nextSpells = new ArrayList<>();
                if (data.spells != null) {
                    for (SpellEntry e : data.spells) {
                        if (e == null || e.spellId == null || e.spellId.isBlank()) continue;
                        if (isAvailable() && !IronsSpellbooksBridge.isRegisteredSpell(e.spellId)) continue;
                        nextSpells.add(new SpellEntry(nextSpells.size(), e.spellId, Math.max(1, Math.min(50, e.level)), true));
                    }
                }
                if (scroll && nextSpells.size() > 1) {
                    nextSpells = new ArrayList<>(nextSpells.subList(0, 1));
                }
                int maxSlots = scroll ? 1 : Math.max(Math.max(1, nextSpells.size()), Math.min(20, data.maxSpells));
                return IronsSpellbooksBridge.writeContainer(stack,
                        new SpellContainerState(true, maxSlots, !scroll && data.spellWheel,
                                !scroll && data.mustEquip, data.improved, nextSpells));
            }
            case SpellBindingRuleData.MODE_ADD_SPELL -> {
                if (data.spellId == null || data.spellId.isBlank()) return false;
                if (isAvailable() && !IronsSpellbooksBridge.isRegisteredSpell(data.spellId)) return false;
                int lv = Math.max(1, Math.min(50, data.level));
                List<SpellEntry> spells = new ArrayList<>();
                for (SpellEntry e : cur.spells()) spells.add(e.copy());

                boolean updatedExisting = false;
                for (SpellEntry e : spells) {
                    if (e.spellId.equalsIgnoreCase(data.spellId)) {
                        e.level = Math.max(e.level, lv);
                        e.locked = true;
                        updatedExisting = true;
                        break;
                    }
                }
                if (!updatedExisting) {
                    if (scroll) {
                        spells.clear();
                        spells.add(new SpellEntry(0, data.spellId, lv, true));
                    } else {
                        if (spells.size() >= cur.maxSpells() && !data.autoExpandSlots) return false;
                        spells.add(new SpellEntry(spells.size(), data.spellId, lv, true));
                    }
                }
                int nextMax = scroll ? 1 : Math.max(cur.maxSpells(), Math.min(20, spells.size()));
                if (!scroll && spells.size() > nextMax) return false;
                return IronsSpellbooksBridge.writeContainer(stack,
                        new SpellContainerState(true, nextMax, !scroll && cur.spellWheel(),
                                !scroll && cur.mustEquip(), cur.improved(), spells));
            }
            case SpellBindingRuleData.MODE_REPLACE_SPELL -> {
                if (data.fromSpellId == null || data.fromSpellId.isBlank()
                        || data.spellId == null || data.spellId.isBlank()) return false;
                if (isAvailable() && !IronsSpellbooksBridge.isRegisteredSpell(data.spellId)) return false;
                if (!cur.present() || cur.spells().isEmpty()) return true;
                List<SpellEntry> spells = new ArrayList<>();
                boolean changed = false;
                for (SpellEntry e : cur.spells()) {
                    if (e.spellId.equalsIgnoreCase(data.fromSpellId)) {
                        spells.add(new SpellEntry(spells.size(), data.spellId,
                                data.level > 0 ? Math.max(1, Math.min(50, data.level)) : e.level, true));
                        changed = true;
                    } else {
                        spells.add(e.copy());
                    }
                }
                if (!changed) return true;
                return IronsSpellbooksBridge.writeContainer(stack,
                        new SpellContainerState(true, Math.max(cur.maxSpells(), spells.size()),
                                cur.spellWheel(), cur.mustEquip(), cur.improved(), spells));
            }
            case SpellBindingRuleData.MODE_REMOVE_SPELL -> {
                if (data.spellId == null || data.spellId.isBlank()) return false;
                if (!cur.present() || cur.spells().isEmpty()) return true;
                List<SpellEntry> spells = new ArrayList<>();
                boolean removed = false;
                for (SpellEntry e : cur.spells()) {
                    if (e.spellId.equalsIgnoreCase(data.spellId)) {
                        removed = true;
                    } else {
                        spells.add(new SpellEntry(spells.size(), e.spellId, e.level, e.locked));
                    }
                }
                if (!removed) return true;
                if (spells.isEmpty() && !innate) {
                    return IronsSpellbooksBridge.writeContainer(stack,
                            new SpellContainerState(false, 1, false, false, false, List.of()));
                }
                return IronsSpellbooksBridge.writeContainer(stack,
                        new SpellContainerState(true, cur.maxSpells(), cur.spellWheel(),
                                cur.mustEquip(), cur.improved(), spells));
            }
            default -> {
                return false;
            }
        }
    }

    public List<String> getInscribedSpellSummary(ItemStack stack) {
        List<String> out = new ArrayList<>();
        SpellContainerState state = IronsSpellbooksBridge.readContainer(stack);
        for (int i = 0; i < state.spells().size(); i++) {
            SpellEntry sp = state.spells().get(i);
            String name = IronsSpellbooksBridge.getSpellDisplayName(sp.spellId);
            out.add("#" + (i + 1) + " " + name + " Lv." + sp.level);
        }
        return out;
    }

    @Override
    public CompoundTag readFields(ItemStack stack, String propertyKey) {
        return IronsSpellbooksBridge.readRawContainerSnapshot(stack);
    }

    @Override
    public boolean restoreField(ItemStack stack, String propertyKey, String field, @Nullable Tag original) {
        return IronsSpellbooksBridge.restoreRawContainerField(stack, field, original);
    }
}
