package com.vae.compat.irons;

import com.vae.compat.curios.CuriosBridge;
import com.vae.compat.irons.SpellBindingRuleData.SpellEntry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Zero-hard-dependency reflection bridge to Iron's Spells 'n Spellbooks (1.20.1).
 * Supports both modern 1.20.1 ISpellContainer ("irons_spellbooks:spell_container")
 * and legacy 1.20.1 ("ISB_Spells"), dynamically discovers all registered spells
 * (including addon mods), and safely reads/writes bound spell containers on any item.
 */
public final class IronsSpellbooksBridge {
    public static final String MOD_ID = "irons_spellbooks";
    public static final String TAG_MODERN = "irons_spellbooks:spell_container";
    public static final String TAG_LEGACY = "ISB_Spells";

    public record SpellInfo(
            String id,
            String displayName,
            String schoolId,
            String schoolName,
            int schoolColor,
            @Nullable ResourceLocation iconTexture,
            int minLevel,
            int maxLevel,
            String castTypeLabel,
            int baseManaCost,
            int cooldownTicks
    ) {
    }

    public record SpellContainerState(
            boolean present,
            int maxSpells,
            boolean spellWheel,
            boolean mustEquip,
            boolean improved,
            List<SpellEntry> spells
    ) {
        public SpellContainerState copy() {
            List<SpellEntry> copied = new ArrayList<>(spells.size());
            for (SpellEntry e : spells) copied.add(e.copy());
            return new SpellContainerState(present, maxSpells, spellWheel, mustEquip, improved, copied);
        }
    }

    private static boolean reflectionInit = false;
    private static boolean apiReady = false;

    private static Class<?> clsSpellRegistry;
    private static Class<?> clsISpellContainer;
    private static Class<?> clsISpellContainerMutable;
    private static Class<?> clsAbstractSpell;
    private static Class<?> clsSpellSlot;
    private static Class<?> clsSpellData;
    private static Class<?> clsSchoolType;
    private static Class<?> clsPresetContainer;
    private static Class<?> clsSpellBook;
    private static Class<?> clsScroll;

    private static Method mGetEnabledSpells;
    private static Method mGetSpellByString;
    private static Method mSpellNone;

    private static Method mIsSpellContainer;
    private static Method mContainerGet;
    private static Method mContainerCreate;
    private static Method mContainerSet;
    private static Method mContainerRemove;
    private static Method mContainerMutableCopy;
    private static Method mContainerGetMaxCount;
    private static Method mContainerMustEquip;
    private static Method mContainerIsSpellWheel;
    private static Method mContainerIsImproved;
    private static Method mContainerGetActiveSpells;

    private static Method mMutSetImproved;
    private static Method mMutAddSpellAtIndex;
    private static Method mMutToImmutable;

    private static Method mPresetInit;
    private static Method mBookGetMaxSlots;

    private static Method mSlotGetSpell;
    private static Method mSlotGetLevel;
    private static Method mSlotIsLocked;
    private static Method mSlotIndex;

    private static Method mSpellGetId;
    private static Method mSpellGetDisplayName;
    private static Method mSpellGetIcon;
    private static Method mSpellGetSchool;
    private static Method mSpellGetMinLevel;
    private static Method mSpellGetMaxLevel;
    private static Method mSpellGetCastType;
    private static Method mSpellGetManaCost;
    private static Method mSpellGetCooldown;

    private static Method mSchoolGetId;
    private static Method mSchoolGetDisplayName;
    private static Method mSchoolGetColor;

    private IronsSpellbooksBridge() {
    }

    public static boolean isLoaded() {
        try {
            return ModList.get() != null && ModList.get().isLoaded(MOD_ID);
        } catch (Throwable t) {
            return false;
        }
    }

    private static synchronized void ensureReflection() {
        if (reflectionInit) return;
        reflectionInit = true;
        if (!isLoaded()) return;
        try {
            clsSpellRegistry = Class.forName("io.redspace.ironsspellbooks.api.registry.SpellRegistry");
            clsISpellContainer = Class.forName("io.redspace.ironsspellbooks.api.spells.ISpellContainer");
            clsAbstractSpell = Class.forName("io.redspace.ironsspellbooks.api.spells.AbstractSpell");
            clsSpellData = Class.forName("io.redspace.ironsspellbooks.api.spells.SpellData");
            clsSchoolType = Class.forName("io.redspace.ironsspellbooks.api.spells.SchoolType");
            clsPresetContainer = findClass("io.redspace.ironsspellbooks.api.spells.IPresetSpellContainer");
            clsISpellContainerMutable = findClass("io.redspace.ironsspellbooks.api.spells.ISpellContainerMutable");
            clsSpellSlot = findClass("io.redspace.ironsspellbooks.api.spells.SpellSlot");
            clsSpellBook = findClass("io.redspace.ironsspellbooks.item.SpellBook");
            clsScroll = findClass("io.redspace.ironsspellbooks.item.Scroll");

            mGetEnabledSpells = findMethod(clsSpellRegistry, "getEnabledSpells");
            mGetSpellByString = findMethod(clsSpellRegistry, "getSpell", String.class);
            mSpellNone = findMethod(clsSpellRegistry, "none");

            mIsSpellContainer = findMethod(clsISpellContainer, "isSpellContainer", ItemStack.class);
            mContainerGet = findMethod(clsISpellContainer, "get", ItemStack.class);
            mContainerCreate = findMethod(clsISpellContainer, "create", int.class, boolean.class, boolean.class);
            mContainerSet = findMethod(clsISpellContainer, "set", ItemStack.class, clsISpellContainer);
            mContainerRemove = findMethod(clsISpellContainer, "remove", ItemStack.class);
            mContainerMutableCopy = findMethod(clsISpellContainer, "mutableCopy");
            mContainerGetMaxCount = findMethod(clsISpellContainer, "getMaxSpellCount");
            mContainerMustEquip = findMethod(clsISpellContainer, "mustEquip");
            mContainerIsSpellWheel = findMethod(clsISpellContainer, "isSpellWheel");
            mContainerIsImproved = findMethod(clsISpellContainer, "isImproved");
            mContainerGetActiveSpells = findMethod(clsISpellContainer, "getActiveSpells");

            if (clsISpellContainerMutable != null) {
                mMutSetImproved = findMethod(clsISpellContainerMutable, "setImproved", boolean.class);
                mMutAddSpellAtIndex = findMethod(clsISpellContainerMutable, "addSpellAtIndex", clsAbstractSpell, int.class, int.class, boolean.class);
                mMutToImmutable = findMethod(clsISpellContainerMutable, "toImmutable");
            }
            if (clsPresetContainer != null) {
                mPresetInit = findMethod(clsPresetContainer, "initializeSpellContainer", ItemStack.class);
            }
            if (clsSpellBook != null) {
                mBookGetMaxSlots = findMethod(clsSpellBook, "getMaxSpellSlots");
            }
            if (clsSpellSlot != null) {
                mSlotGetSpell = findMethod(clsSpellSlot, "getSpell");
                mSlotGetLevel = findMethod(clsSpellSlot, "getLevel");
                mSlotIsLocked = findMethod(clsSpellSlot, "isLocked");
                mSlotIndex = findMethod(clsSpellSlot, "index");
            }

            mSpellGetId = findMethod(clsAbstractSpell, "getSpellId");
            mSpellGetDisplayName = findMethod(clsAbstractSpell, "getDisplayName", Player.class);
            mSpellGetIcon = findMethod(clsAbstractSpell, "getSpellIconResource");
            mSpellGetSchool = findMethod(clsAbstractSpell, "getSchoolType");
            mSpellGetMinLevel = findMethod(clsAbstractSpell, "getMinLevel");
            mSpellGetMaxLevel = findMethod(clsAbstractSpell, "getMaxLevel");
            mSpellGetCastType = findMethod(clsAbstractSpell, "getCastType");
            mSpellGetManaCost = findMethod(clsAbstractSpell, "getManaCost", int.class);
            mSpellGetCooldown = findMethod(clsAbstractSpell, "getSpellCooldown");

            mSchoolGetId = findMethod(clsSchoolType, "getId");
            mSchoolGetDisplayName = findMethod(clsSchoolType, "getDisplayName");
            mSchoolGetColor = findMethod(clsSchoolType, "getTargetingColor");

            apiReady = mGetEnabledSpells != null && mSpellGetId != null;
        } catch (Throwable ignored) {
            apiReady = false;
        }
    }

    @Nullable
    private static Class<?> findClass(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    @Nullable
    private static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        if (cls == null) return null;
        try {
            return cls.getMethod(name, params);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    public static boolean isInnateSpellItem(Item item) {
        if (item == null) return false;
        ensureReflection();
        if (clsPresetContainer != null && clsPresetContainer.isInstance(item)) return true;
        if (clsSpellBook != null && clsSpellBook.isInstance(item)) return true;
        if (clsScroll != null && clsScroll.isInstance(item)) return true;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        if (id != null && MOD_ID.equals(id.getNamespace())) {
            String path = id.getPath();
            if (path.contains("spell_book") || path.contains("spellbook") || path.contains("scroll") || path.contains("staff")) {
                return true;
            }
        }
        String cls = item.getClass().getName().toLowerCase(Locale.ROOT);
        return cls.contains("spellbook") || cls.contains("spellcontainer");
    }

    public static boolean isScrollItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        ensureReflection();
        if (clsScroll != null && clsScroll.isInstance(stack.getItem())) return true;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && MOD_ID.equals(id.getNamespace()) && id.getPath().contains("scroll");
    }

    public static boolean isSpellBookItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        ensureReflection();
        if (clsSpellBook != null && clsSpellBook.isInstance(stack.getItem())) return true;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && (id.getPath().contains("spell_book") || id.getPath().contains("spellbook"));
    }

    public static boolean hasRawSpellContainerTag(ItemStack stack) {
        if (stack.isEmpty() || !stack.hasTag()) return false;
        CompoundTag tag = stack.getTag();
        return tag.contains(TAG_MODERN, Tag.TAG_COMPOUND) || tag.contains(TAG_LEGACY, Tag.TAG_COMPOUND);
    }

    public static boolean hasContainerOrInnate(ItemStack stack) {
        if (stack.isEmpty()) return false;
        return hasRawSpellContainerTag(stack) || isInnateSpellItem(stack.getItem());
    }

    public static boolean isRegisteredSpell(String spellId) {
        if (spellId == null || spellId.isBlank()) return false;
        ensureReflection();
        if (!apiReady || mGetSpellByString == null) return spellId.contains(":");
        try {
            Object spell = mGetSpellByString.invoke(null, spellId);
            if (spell == null) return false;
            Object none = mSpellNone != null ? mSpellNone.invoke(null) : null;
            return !spell.equals(none);
        } catch (Throwable t) {
            return false;
        }
    }

    public static List<SpellInfo> getAllSpells() {
        ensureReflection();
        if (!apiReady || mGetEnabledSpells == null) return List.of();
        List<SpellInfo> out = new ArrayList<>();
        try {
            Object rawList = mGetEnabledSpells.invoke(null);
            Object none = mSpellNone != null ? mSpellNone.invoke(null) : null;
            if (rawList instanceof List<?> list) {
                for (Object spellObj : list) {
                    if (spellObj == null || spellObj.equals(none)) continue;
                    SpellInfo info = extractSpellInfo(spellObj);
                    if (info != null) out.add(info);
                }
            }
        } catch (Throwable ignored) {
        }
        out.sort(Comparator.comparing(SpellInfo::schoolId).thenComparing(SpellInfo::displayName));
        return out;
    }

    @Nullable
    public static SpellInfo getSpellInfo(String spellId) {
        if (spellId == null || spellId.isBlank()) return null;
        ensureReflection();
        if (!apiReady || mGetSpellByString == null) return null;
        try {
            Object spellObj = mGetSpellByString.invoke(null, spellId);
            Object none = mSpellNone != null ? mSpellNone.invoke(null) : null;
            if (spellObj == null || spellObj.equals(none)) return null;
            return extractSpellInfo(spellObj);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static String getSpellDisplayName(String spellId) {
        SpellInfo info = getSpellInfo(spellId);
        if (info != null && !info.displayName().isBlank()) return info.displayName();
        if (spellId == null) return "";
        int colon = spellId.indexOf(':');
        return colon >= 0 ? spellId.substring(colon + 1).replace('_', ' ') : spellId;
    }

    @Nullable
    private static SpellInfo extractSpellInfo(Object spellObj) {
        try {
            String id = String.valueOf(mSpellGetId.invoke(spellObj));
            if (id.isBlank() || id.endsWith(":none")) return null;
            String displayName = id;
            if (mSpellGetDisplayName != null) {
                Object comp = mSpellGetDisplayName.invoke(spellObj, new Object[]{null});
                if (comp instanceof Component c) displayName = c.getString();
            }
            ResourceLocation icon = null;
            if (mSpellGetIcon != null) {
                Object rl = mSpellGetIcon.invoke(spellObj);
                if (rl instanceof ResourceLocation res) icon = res;
            }
            String schoolId = "irons_spellbooks:unknown";
            String schoolName = "其他";
            int schoolColor = 0xFFAA9ADB;
            if (mSpellGetSchool != null) {
                Object school = mSpellGetSchool.invoke(spellObj);
                if (school != null) {
                    if (mSchoolGetId != null && mSchoolGetId.invoke(school) instanceof ResourceLocation sid) {
                        schoolId = sid.toString();
                    }
                    if (mSchoolGetDisplayName != null && mSchoolGetDisplayName.invoke(school) instanceof Component sc) {
                        schoolName = sc.getString();
                    }
                    if (mSchoolGetColor != null && mSchoolGetColor.invoke(school) instanceof Vector3f rgb) {
                        int r = Math.max(40, Math.min(255, Math.round(rgb.x() * 255f)));
                        int g = Math.max(40, Math.min(255, Math.round(rgb.y() * 255f)));
                        int b = Math.max(40, Math.min(255, Math.round(rgb.z() * 255f)));
                        schoolColor = 0xFF000000 | (r << 16) | (g << 8) | b;
                    }
                }
            }
            int minLv = mSpellGetMinLevel != null ? ((Number) mSpellGetMinLevel.invoke(spellObj)).intValue() : 1;
            int maxLv = mSpellGetMaxLevel != null ? ((Number) mSpellGetMaxLevel.invoke(spellObj)).intValue() : 10;
            String castTypeLabel = "瞬发";
            if (mSpellGetCastType != null) {
                Object ct = mSpellGetCastType.invoke(spellObj);
                if (ct != null) {
                    castTypeLabel = switch (ct.toString()) {
                        case "LONG" -> "长按吟唱";
                        case "CONTINUOUS" -> "持续引导";
                        case "NONE" -> "被动";
                        default -> "瞬发";
                    };
                }
            }
            int manaCost = mSpellGetManaCost != null ? ((Number) mSpellGetManaCost.invoke(spellObj, Math.max(1, minLv))).intValue() : 0;
            int cooldown = mSpellGetCooldown != null ? ((Number) mSpellGetCooldown.invoke(spellObj)).intValue() : 0;
            return new SpellInfo(id, displayName, schoolId, schoolName, schoolColor, icon, minLv, maxLv, castTypeLabel, manaCost, cooldown);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static SpellContainerState defaultEmptyStateFor(ItemStack stack) {
        if (isScrollItem(stack)) {
            return new SpellContainerState(false, 1, false, false, false, List.of());
        }
        if (isSpellBookItem(stack)) {
            return new SpellContainerState(false, inferDefaultMaxSpells(stack.getItem()), true, true, false, List.of());
        }
        boolean mustEquip = stack.getItem() instanceof ArmorItem
                || !CuriosBridge.getValidCurioSlotsFor(stack).isEmpty();
        return new SpellContainerState(false, 1, true, mustEquip, false, List.of());
    }

    public static int inferDefaultMaxSpells(Item item) {
        ensureReflection();
        if (clsSpellBook != null && clsSpellBook.isInstance(item) && mBookGetMaxSlots != null) {
            try {
                int slots = ((Number) mBookGetMaxSlots.invoke(item)).intValue();
                if (slots > 0) return slots;
            } catch (Throwable ignored) {
            }
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        if (id == null) return 6;
        String p = id.getPath();
        if (p.contains("netherite") || p.contains("dragonskin") || p.contains("blaze")) return 12;
        if (p.contains("diamond") || p.contains("evoker") || p.contains("ruined")) return 10;
        if (p.contains("gold") || p.contains("necronomicon")) return 8;
        if (p.contains("iron")) return 6;
        if (p.contains("copper")) return 5;
        if (p.contains("scroll")) return 1;
        return 1;
    }

    /**
     * Reads the effective spell container on this ItemStack (without mutating the input stack).
     * Automatically probes IPresetSpellContainer items on a copy to discover true innate preset spells.
     */
    public static SpellContainerState readContainer(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return new SpellContainerState(false, 1, true, false, false, List.of());
        }
        ensureReflection();

        ItemStack probe = stack;
        if (apiReady && clsPresetContainer != null && clsPresetContainer.isInstance(stack.getItem())
                && mPresetInit != null && !hasRawSpellContainerTag(stack)) {
            probe = stack.copy();
            try {
                mPresetInit.invoke(probe.getItem(), probe);
            } catch (Throwable ignored) {
            }
        }

        if (apiReady && mIsSpellContainer != null && mContainerGet != null && mContainerGetActiveSpells != null) {
            try {
                boolean has = Boolean.TRUE.equals(mIsSpellContainer.invoke(null, probe));
                if (has) {
                    Object container = mContainerGet.invoke(null, probe);
                    if (container != null) {
                        int maxSpells = mContainerGetMaxCount != null ? ((Number) mContainerGetMaxCount.invoke(container)).intValue() : 1;
                        boolean wheel = mContainerIsSpellWheel == null || Boolean.TRUE.equals(mContainerIsSpellWheel.invoke(container));
                        boolean mustEquip = mContainerMustEquip != null && Boolean.TRUE.equals(mContainerMustEquip.invoke(container));
                        boolean improved = mContainerIsImproved != null && Boolean.TRUE.equals(mContainerIsImproved.invoke(container));
                        List<SpellEntry> entries = new ArrayList<>();
                        Object activeRaw = mContainerGetActiveSpells.invoke(container);
                        if (activeRaw instanceof List<?> activeList && mSlotGetSpell != null && mSlotGetLevel != null
                                && mSlotIsLocked != null && mSlotIndex != null) {
                            for (Object slotObj : activeList) {
                                if (slotObj == null) continue;
                                Object sp = mSlotGetSpell.invoke(slotObj);
                                if (sp == null) continue;
                                String sid = String.valueOf(mSpellGetId.invoke(sp));
                                if (sid.isBlank() || sid.endsWith(":none")) continue;
                                int lv = ((Number) mSlotGetLevel.invoke(slotObj)).intValue();
                                boolean locked = Boolean.TRUE.equals(mSlotIsLocked.invoke(slotObj));
                                int idx = ((Number) mSlotIndex.invoke(slotObj)).intValue();
                                entries.add(new SpellEntry(idx, sid, Math.max(1, lv), locked));
                            }
                        }
                        entries.sort(Comparator.comparingInt(e -> e.index));
                        return new SpellContainerState(true, Math.max(1, maxSpells), wheel, mustEquip, improved, entries);
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        // Fallback: direct NBT read (supports unit tests & older Iron's Spells versions)
        CompoundTag raw = findRawContainerTag(probe);
        if (raw != null) {
            return parseFromNbt(raw);
        }
        return defaultEmptyStateFor(stack);
    }

    /**
     * Writes the given SpellContainerState directly onto the live ItemStack.
     * Prefers Iron's Spells' native ISpellContainer.set(...) API so both modern and legacy builds stay compatible.
     */
    public static boolean writeContainer(ItemStack stack, SpellContainerState state) {
        if (stack == null || stack.isEmpty() || state == null) return false;
        ensureReflection();

        if (!state.present()) {
            removeContainerTags(stack);
            return true;
        }

        // Normalize & deduplicate spells by spellId (Iron's Spells enforces unique spells per container)
        List<SpellEntry> cleanSpells = new ArrayList<>();
        Set<String> seenIds = new LinkedHashSet<>();
        for (SpellEntry e : state.spells()) {
            if (e == null || e.spellId == null || e.spellId.isBlank()) continue;
            if (!seenIds.add(e.spellId)) continue;
            cleanSpells.add(new SpellEntry(cleanSpells.size(), e.spellId, Math.max(1, Math.min(50, e.level)), e.locked));
        }

        int maxSpells = isScrollItem(stack) ? 1 : Math.max(Math.max(1, cleanSpells.size()), Math.min(20, state.maxSpells()));
        boolean wheel = !isScrollItem(stack) && state.spellWheel();
        boolean mustEquip = !isScrollItem(stack) && state.mustEquip();

        if (apiReady && mContainerCreate != null && mContainerMutableCopy != null
                && mMutAddSpellAtIndex != null && mMutToImmutable != null && mContainerSet != null
                && mGetSpellByString != null) {
            try {
                Object base = mContainerCreate.invoke(null, maxSpells, wheel, mustEquip);
                Object mut = mContainerMutableCopy.invoke(base);
                if (mMutSetImproved != null && state.improved()) {
                    mMutSetImproved.invoke(mut, true);
                }
                Object none = mSpellNone != null ? mSpellNone.invoke(null) : null;
                int slotIdx = 0;
                for (SpellEntry e : cleanSpells) {
                    Object spellObj = mGetSpellByString.invoke(null, e.spellId);
                    if (spellObj == null || spellObj.equals(none)) continue;
                    mMutAddSpellAtIndex.invoke(mut, spellObj, e.level, slotIdx++, e.locked);
                }
                Object imm = mMutToImmutable.invoke(mut);
                mContainerSet.invoke(null, stack, imm);
                // Remove stale legacy tag so modern & legacy keys never diverge
                if (stack.hasTag() && stack.getTag().contains(TAG_MODERN) && stack.getTag().contains(TAG_LEGACY)) {
                    stack.getTag().remove(TAG_LEGACY);
                }
                return true;
            } catch (Throwable ignored) {
            }
        }

        // Direct NBT fallback (for older 1.20.1 Iron's Spells or headless unit tests)
        String key = (stack.hasTag() && stack.getTag().contains(TAG_MODERN)) ? TAG_MODERN : TAG_LEGACY;
        CompoundTag tag = toNbt(maxSpells, wheel, mustEquip, state.improved(), cleanSpells);
        stack.getOrCreateTag().put(key, tag);
        return true;
    }

    public static void removeContainerTags(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        ensureReflection();
        if (apiReady && mContainerRemove != null) {
            try {
                mContainerRemove.invoke(null, stack);
            } catch (Throwable ignored) {
            }
        }
        if (stack.hasTag()) {
            CompoundTag root = stack.getTag();
            root.remove(TAG_MODERN);
            root.remove(TAG_LEGACY);
            if (root.isEmpty()) stack.setTag(null);
        }
    }

    public static CompoundTag readRawContainerSnapshot(ItemStack stack) {
        CompoundTag fields = new CompoundTag();
        if (stack == null || stack.isEmpty() || !stack.hasTag()) return fields;
        CompoundTag root = stack.getTag();
        if (root.contains(TAG_MODERN)) fields.put(TAG_MODERN, root.get(TAG_MODERN).copy());
        if (root.contains(TAG_LEGACY)) fields.put(TAG_LEGACY, root.get(TAG_LEGACY).copy());
        return fields;
    }

    public static boolean restoreRawContainerField(ItemStack stack, String field, @Nullable Tag original) {
        if (stack == null || stack.isEmpty()) return false;
        if (!TAG_MODERN.equals(field) && !TAG_LEGACY.equals(field)) return false;
        if (original == null) {
            if (stack.hasTag()) {
                CompoundTag root = stack.getTag();
                root.remove(field);
                if (root.isEmpty()) stack.setTag(null);
            }
        } else {
            stack.getOrCreateTag().put(field, original.copy());
        }
        return true;
    }

    @Nullable
    private static CompoundTag findRawContainerTag(ItemStack stack) {
        if (!stack.hasTag()) return null;
        CompoundTag root = stack.getTag();
        if (root.contains(TAG_MODERN, Tag.TAG_COMPOUND)) return root.getCompound(TAG_MODERN);
        if (root.contains(TAG_LEGACY, Tag.TAG_COMPOUND)) return root.getCompound(TAG_LEGACY);
        return null;
    }

    private static SpellContainerState parseFromNbt(CompoundTag tag) {
        int maxSpells = tag.contains("maxSpells", Tag.TAG_ANY_NUMERIC) ? Math.max(1, tag.getInt("maxSpells")) : 1;
        boolean wheel = !tag.contains("spellWheel") || tag.getBoolean("spellWheel");
        boolean mustEquip = tag.getBoolean("mustEquip");
        boolean improved = tag.getBoolean("improved");
        List<SpellEntry> spells = new ArrayList<>();
        ListTag data = tag.getList("data", Tag.TAG_COMPOUND);
        for (int i = 0; i < data.size(); i++) {
            CompoundTag sp = data.getCompound(i);
            String id = sp.getString("id");
            if (id.isBlank()) continue;
            int idx = sp.contains("index", Tag.TAG_ANY_NUMERIC) ? sp.getInt("index") : i;
            int lv = Math.max(1, sp.getInt("level"));
            boolean locked = sp.getBoolean("locked");
            spells.add(new SpellEntry(idx, id, lv, locked));
        }
        spells.sort(Comparator.comparingInt(e -> e.index));
        return new SpellContainerState(true, maxSpells, wheel, mustEquip, improved, spells);
    }

    private static CompoundTag toNbt(int maxSpells, boolean spellWheel, boolean mustEquip, boolean improved, List<SpellEntry> spells) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("maxSpells", maxSpells);
        tag.putBoolean("spellWheel", spellWheel);
        tag.putBoolean("mustEquip", mustEquip);
        if (improved) tag.putBoolean("improved", true);
        ListTag data = new ListTag();
        for (int i = 0; i < spells.size(); i++) {
            SpellEntry e = spells.get(i);
            CompoundTag sp = new CompoundTag();
            sp.putString("id", e.spellId);
            sp.putInt("index", i);
            sp.putInt("level", Math.max(1, e.level));
            sp.putBoolean("locked", e.locked);
            data.add(sp);
        }
        tag.put("data", data);
        return tag;
    }
}
