package com.vae.compat.apotheosis;

import com.vae.compat.apotheosis.ApotheosisRuleData.AffixEntry;
import com.vae.compat.apotheosis.ApotheosisRuleData.GemSlotEntry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Zero-hard-dependency reflection bridge to Apotheosis 1.20.1 (Adventure Module).
 * Safely discovers LootRarities, Affixes, Gems, and LootCategories at runtime, renders
 * authentic localized effect previews, and reads/writes affix_data NBT cleanly.
 */
public final class ApotheosisBridge {
    public static final String MOD_ID = "apotheosis";
    public static final String GEM_ITEM_ID = "apotheosis:gem";

    public static final String TAG_AFFIX_DATA = "affix_data";
    public static final String TAG_SOCKETS = "sockets";
    public static final String TAG_GEMS = "gems";
    public static final String TAG_RARITY = "rarity";
    public static final String TAG_AFFIXES = "affixes";
    public static final String TAG_NAME = "name";
    public static final String TAG_GEM = "gem";
    static final String TAG_GEM_UUIDS = "uuids";

    public static final String FIELD_SOCKETS = "sockets";
    public static final String FIELD_RARITY = "rarity";
    public static final String FIELD_AFFIXES = "affixes";
    public static final String FIELD_GEMS = "gems";
    public static final String FIELD_NAME = "name";
    public static final String FIELD_GEM = "gem";
    static final String FIELD_GEM_UUIDS = "uuids";

    public static final String TYPE_ALL = "ALL";
    public static final String TYPE_STAT = "STAT";
    public static final String TYPE_ABILITY = "ABILITY";
    public static final String TYPE_POTION = "POTION";
    public static final String TYPE_DURABILITY = "DURABILITY";
    public static final String TYPE_OTHER = "OTHER";

    public record RarityInfo(
            String id,
            String displayName,
            int colorRgb,
            int ordinal
    ) {
        public int argb() {
            return 0xFF000000 | (colorRgb & 0xFFFFFF);
        }
    }

    public record AffixInfo(
            String id,
            String displayName,
            String previewDesc,
            String type,
            String typeLabel,
            String namespace,
            boolean compatibleWithStack,
            boolean compatibleWithRarity,
            @Nullable String minSupportedRarityId,
            List<String> synonyms
    ) {
    }

    public record GemInfo(
            String id,
            String baseName,
            String displayName,
            String bonusPreview,
            boolean unique,
            String minRarityId,
            String maxRarityId,
            String namespace,
            boolean compatibleWithStack,
            ItemStack previewStack,
            List<String> synonyms
    ) {
    }

    public record EquipmentState(
            boolean supported,
            boolean gemItem,
            String lootCategoryName,
            int baseSockets,
            int effectiveSockets,
            ApotheosisRuleData profile
    ) {
        public int extraEventSockets() {
            return effectiveSockets - baseSockets;
        }

        public boolean hasAnyData() {
            if (gemItem) {
                return !profile.gemItemId.isEmpty() || !profile.rarityId.isEmpty();
            }
            return baseSockets > 0
                    || !profile.rarityId.isEmpty()
                    || !profile.affixes.isEmpty()
                    || !profile.gems.isEmpty();
        }
    }

    private static boolean reflectionInit = false;
    private static boolean adventureEnabled = false;
    private static boolean apiReady = false;

    private static Class<?> clsLootCategory;
    private static Class<?> clsLootRarity;
    private static Class<?> clsAffix;
    private static Class<?> clsGem;
    private static Class<?> clsGemItem;

    private static Object rarityRegistryInst;
    private static Object affixRegistryInst;
    private static Object gemRegistryInst;

    private static Method mCatForItem;
    private static Method mCatIsNone;
    private static Method mCatGetName;
    private static Method mCatGetDescId;

    private static Method mRarityGetOrdered;
    private static Method mRarityHolder;
    private static Method mRarityByLegacy;
    private static Method mRarityGetColor;
    private static Method mRarityOrdinal;
    private static Method mRarityToComponent;

    private static Method mHolderIsBound;
    private static Method mHolderGet;
    private static Method mHolderGetId;

    private static Method mAffixRegGetValues;
    private static Method mAffixRegHolder;
    private static Method mAffixGetId;
    private static Method mAffixGetType;
    private static Method mAffixCanApplyTo;
    private static Method mAffixGetName;
    private static Method mAffixGetDescription;

    private static Method mSocketGetSockets;
    private static final ThreadLocal<Boolean> QUERYING_SOCKETS = new ThreadLocal<>();

    private static Method mGemRegGetValues;
    private static Method mGemRegHolder;
    private static Method mGemRegCreateStack;
    private static Method mGemGetId;
    private static Method mGemIsUnique;
    private static Method mGemGetMinRarity;
    private static Method mGemGetMaxRarity;
    private static Method mGemClamp;
    private static Method mGemIsValidIn;
    private static Method mGemAddInfo;

    private static Method mGemItemGetUUIDs;
    private static Method mGemInstSocketed;
    private static Method mGemInstIsValid;
    private static Method mGemInstBonusTooltip;

    private ApotheosisBridge() {
    }

    public static boolean isLoaded() {
        try {
            if (ModList.get() == null || !ModList.get().isLoaded(MOD_ID)) return false;
            ensureReflection();
            return adventureEnabled;
        } catch (Throwable t) {
            return false;
        }
    }

    private static synchronized void ensureReflection() {
        if (reflectionInit) return;
        reflectionInit = true;
        adventureEnabled = false;
        apiReady = false;
        try {
            if (ModList.get() == null || !ModList.get().isLoaded(MOD_ID)) return;
            Class<?> clsApoth = findClass("dev.shadowsoffire.apotheosis.Apotheosis");
            adventureEnabled = true;
            if (clsApoth != null) {
                try {
                    Field fAdv = clsApoth.getField("enableAdventure");
                    adventureEnabled = fAdv.getBoolean(null);
                } catch (Throwable ignored) {
                }
            }
            if (!adventureEnabled) return;

            clsLootCategory = findClass("dev.shadowsoffire.apotheosis.adventure.loot.LootCategory");
            clsLootRarity = findClass("dev.shadowsoffire.apotheosis.adventure.loot.LootRarity");
            Class<?> clsRarityReg = findClass("dev.shadowsoffire.apotheosis.adventure.loot.RarityRegistry");
            Class<?> clsHolder = findClass("dev.shadowsoffire.placebo.reload.DynamicHolder");
            clsAffix = findClass("dev.shadowsoffire.apotheosis.adventure.affix.Affix");
            Class<?> clsAffixReg = findClass("dev.shadowsoffire.apotheosis.adventure.affix.AffixRegistry");
            Class<?> clsSocketHelper = findClass("dev.shadowsoffire.apotheosis.adventure.socket.SocketHelper");
            clsGem = findClass("dev.shadowsoffire.apotheosis.adventure.socket.gem.Gem");
            clsGemItem = findClass("dev.shadowsoffire.apotheosis.adventure.socket.gem.GemItem");
            Class<?> clsGemReg = findClass("dev.shadowsoffire.apotheosis.adventure.socket.gem.GemRegistry");
            Class<?> clsGemInst = findClass("dev.shadowsoffire.apotheosis.adventure.socket.gem.GemInstance");

            if (clsLootCategory != null) {
                mCatForItem = findMethod(clsLootCategory, "forItem", ItemStack.class);
                mCatIsNone = findMethod(clsLootCategory, "isNone");
                mCatGetName = findMethod(clsLootCategory, "getName");
                mCatGetDescId = findMethod(clsLootCategory, "getDescId");
            }
            if (clsHolder != null) {
                mHolderIsBound = findMethod(clsHolder, "isBound");
                mHolderGet = findMethod(clsHolder, "get");
                mHolderGetId = findMethod(clsHolder, "getId");
            }
            if (clsRarityReg != null) {
                rarityRegistryInst = getStaticField(clsRarityReg, "INSTANCE");
                mRarityGetOrdered = findMethod(clsRarityReg, "getOrderedRarities");
                mRarityHolder = findMethod(clsRarityReg, "holder", ResourceLocation.class);
                mRarityByLegacy = findMethod(clsRarityReg, "byLegacyId", String.class);
            }
            if (clsLootRarity != null) {
                mRarityGetColor = findMethod(clsLootRarity, "getColor");
                mRarityOrdinal = findMethod(clsLootRarity, "ordinal");
                mRarityToComponent = findMethod(clsLootRarity, "toComponent");
            }
            if (clsAffixReg != null) {
                affixRegistryInst = getStaticField(clsAffixReg, "INSTANCE");
                mAffixRegGetValues = findMethod(clsAffixReg, "getValues");
                mAffixRegHolder = findMethod(clsAffixReg, "holder", ResourceLocation.class);
            }
            if (clsAffix != null) {
                mAffixGetId = findMethod(clsAffix, "getId");
                mAffixGetType = findMethod(clsAffix, "getType");
                if (clsLootCategory != null && clsLootRarity != null) {
                    mAffixCanApplyTo = findMethod(clsAffix, "canApplyTo", ItemStack.class, clsLootCategory, clsLootRarity);
                }
                mAffixGetName = findMethod(clsAffix, "getName", boolean.class);
                if (clsLootRarity != null) {
                    mAffixGetDescription = findMethod(clsAffix, "getDescription", ItemStack.class, clsLootRarity, float.class);
                }
            }
            if (clsSocketHelper != null) {
                mSocketGetSockets = findMethod(clsSocketHelper, "getSockets", ItemStack.class);
            }
            if (clsGemReg != null) {
                gemRegistryInst = getStaticField(clsGemReg, "INSTANCE");
                mGemRegGetValues = findMethod(clsGemReg, "getValues");
                mGemRegHolder = findMethod(clsGemReg, "holder", ResourceLocation.class);
                if (clsGem != null && clsLootRarity != null) {
                    mGemRegCreateStack = findMethod(clsGemReg, "createGemStack", clsGem, clsLootRarity);
                }
            }
            if (clsGem != null) {
                mGemGetId = findMethod(clsGem, "getId");
                mGemIsUnique = findMethod(clsGem, "isUnique");
                mGemGetMinRarity = findMethod(clsGem, "getMinRarity");
                mGemGetMaxRarity = findMethod(clsGem, "getMaxRarity");
                if (clsLootRarity != null) {
                    mGemClamp = findMethod(clsGem, "clamp", clsLootRarity);
                    mGemIsValidIn = findMethod(clsGem, "isValidIn", ItemStack.class, ItemStack.class, clsLootRarity);
                    mGemAddInfo = findMethod(clsGem, "addInformation", ItemStack.class, clsLootRarity, Consumer.class);
                }
            }
            if (clsGemItem != null) {
                mGemItemGetUUIDs = findMethod(clsGemItem, "getUUIDs", ItemStack.class);
            }
            if (clsGemInst != null) {
                mGemInstSocketed = findMethod(clsGemInst, "socketed", ItemStack.class, ItemStack.class);
                mGemInstIsValid = findMethod(clsGemInst, "isValid");
                mGemInstBonusTooltip = findMethod(clsGemInst, "getSocketBonusTooltip");
            }

            apiReady = clsLootCategory != null && rarityRegistryInst != null;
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
    private static Method findMethod(@Nullable Class<?> cls, String name, Class<?>... params) {
        if (cls == null) return null;
        try {
            return cls.getMethod(name, params);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    @Nullable
    private static Object getStaticField(@Nullable Class<?> cls, String name) {
        if (cls == null) return null;
        try {
            return cls.getField(name).get(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isGemItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        ensureReflection();
        if (clsGemItem != null && clsGemItem.isInstance(stack.getItem())) return true;
        try {
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
            return id != null && GEM_ITEM_ID.equals(id.toString());
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Nullable
    private static Object resolveLootCategory(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        ensureReflection();
        if (mCatForItem == null) return null;
        try {
            return mCatForItem.invoke(null, stack);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean supportsAffixEquipment(ItemStack stack) {
        if (stack == null || stack.isEmpty() || isGemItem(stack)) return false;
        ensureReflection();
        if (apiReady && mCatForItem != null && mCatIsNone != null) {
            try {
                Object cat = mCatForItem.invoke(null, stack);
                return cat != null && !Boolean.TRUE.equals(mCatIsNone.invoke(cat));
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    public static boolean supportsStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return isGemItem(stack) || supportsAffixEquipment(stack);
    }

    public static String getLootCategoryDisplayName(ItemStack stack) {
        if (isGemItem(stack)) return "宝石";
        Object cat = resolveLootCategory(stack);
        if (cat == null) return "";
        try {
            if (mCatIsNone != null && Boolean.TRUE.equals(mCatIsNone.invoke(cat))) return "";
            if (mCatGetDescId != null) {
                String descId = String.valueOf(mCatGetDescId.invoke(cat));
                String translated = Component.translatable(descId).getString();
                if (translated != null && !translated.equals(descId)) return translated;
            }
            if (mCatGetName != null) {
                return friendlyCategoryName(String.valueOf(mCatGetName.invoke(cat)));
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    public static int readBaseSockets(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasTag()) return 0;
        CompoundTag afx = stack.getTagElement(TAG_AFFIX_DATA);
        if (afx == null || !afx.contains(TAG_SOCKETS, Tag.TAG_ANY_NUMERIC)) return 0;
        return Math.max(0, afx.getInt(TAG_SOCKETS));
    }

    public static int readEffectiveSockets(ItemStack stack) {
        int base = readBaseSockets(stack);
        if (stack == null || stack.isEmpty()) return base;
        ensureReflection();
        if (apiReady && mSocketGetSockets != null && !Boolean.TRUE.equals(QUERYING_SOCKETS.get())) {
            QUERYING_SOCKETS.set(Boolean.TRUE);
            try {
                Object res = mSocketGetSockets.invoke(null, stack);
                if (res instanceof Integer n) return Math.max(0, n);
            } catch (Throwable ignored) {
            } finally {
                QUERYING_SOCKETS.remove();
            }
        }
        return base;
    }

    public static int socketBase(@Nullable Tag value) {
        return value instanceof net.minecraft.nbt.NumericTag number ? Math.max(0, number.getAsInt()) : 0;
    }

    /** Capacity with the given base, querying event handlers against an isolated candidate. */
    public static int previewEffectiveSockets(ItemStack stack, int base) {
        Tag value = base > 0 ? IntTag.valueOf(base) : null;
        return previewEffectiveSockets(stack, value);
    }

    private static int previewEffectiveSockets(ItemStack stack, @Nullable Tag value) {
        ensureReflection();
        if (!apiReady || mSocketGetSockets == null || Boolean.TRUE.equals(QUERYING_SOCKETS.get())) {
            return socketBase(value);
        }
        ItemStack probe = stack.copy();
        setSocketTag(probe, value);
        return readEffectiveSockets(probe);
    }

    public static int readInstalledGemCount(ItemStack stack) {
        return readGemSlots(stack).size();
    }

    public static String readRarityId(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasTag()) return "";
        CompoundTag afx = stack.getTagElement(TAG_AFFIX_DATA);
        if (afx == null || !afx.contains(TAG_RARITY, Tag.TAG_STRING)) return "";
        return normalizeRarityId(afx.getString(TAG_RARITY));
    }

    public static String normalizeRarityId(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return "";
        String trimmed = raw.trim();
        if ("empty".equalsIgnoreCase(trimmed)) return "";
        return trimmed.contains(":") ? trimmed : (MOD_ID + ":" + trimmed);
    }

    public static List<AffixEntry> readAffixes(ItemStack stack) {
        List<AffixEntry> out = new ArrayList<>();
        if (stack == null || stack.isEmpty() || !stack.hasTag()) return out;
        CompoundTag afx = stack.getTagElement(TAG_AFFIX_DATA);
        if (afx == null || !afx.contains(TAG_AFFIXES, Tag.TAG_COMPOUND)) return out;
        CompoundTag map = afx.getCompound(TAG_AFFIXES);
        for (String key : map.getAllKeys()) {
            if (key == null || key.isBlank()) continue;
            float level = map.getFloat(key);
            out.add(new AffixEntry(key, ApotheosisRuleData.clampLevel(level)));
        }
        return out;
    }

    public static List<GemSlotEntry> readGemSlots(ItemStack stack) {
        List<GemSlotEntry> out = new ArrayList<>();
        if (stack == null || stack.isEmpty() || !stack.hasTag()) return out;
        CompoundTag afx = stack.getTagElement(TAG_AFFIX_DATA);
        if (afx == null || !afx.contains(TAG_GEMS, Tag.TAG_LIST)) return out;
        ListTag list = afx.getList(TAG_GEMS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag tag = list.getCompound(i);
            ItemStack gemStack = ItemStack.of(tag);
            if (gemStack.isEmpty()) continue;
            String gemId = gemStack.hasTag() ? gemStack.getTag().getString(TAG_GEM) : "";
            String rarityId = readRarityId(gemStack);
            if (gemId.isBlank() && rarityId.isBlank()) continue;
            out.add(new GemSlotEntry(gemId, rarityId, tag.toString()));
        }
        return out;
    }

    public static EquipmentState readState(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return new EquipmentState(false, false, "", 0, 0, new ApotheosisRuleData());
        }
        boolean gemItem = isGemItem(stack);
        if (gemItem) {
            String gemId = stack.hasTag() ? stack.getTag().getString(TAG_GEM) : "";
            String rarityId = readRarityId(stack);
            return new EquipmentState(true, true, "宝石", 0, 0,
                    ApotheosisRuleData.forGemItem(gemId, rarityId));
        }
        boolean supported = supportsAffixEquipment(stack);
        String catName = getLootCategoryDisplayName(stack);
        int baseSockets = readBaseSockets(stack);
        int effSockets = readEffectiveSockets(stack);
        String rarityId = readRarityId(stack);
        List<AffixEntry> affixes = readAffixes(stack);
        List<GemSlotEntry> gems = readGemSlots(stack);
        return new EquipmentState(supported, false, catName, baseSockets, effSockets,
                ApotheosisRuleData.forEquipment(rarityId, affixes, gems));
    }

    // ===== Writing & Snapshot / Rollback =====

    public static boolean writeSockets(ItemStack stack, int targetSockets) {
        if (stack == null || stack.isEmpty()) return false;
        int clamped = ApotheosisRuleData.clampSockets(targetSockets);
        int installed = readInstalledGemCount(stack);
        Tag value = clamped > 0 ? IntTag.valueOf(clamped) : null;
        if (installed > 0 && previewEffectiveSockets(stack, value) < installed) return false;
        setSocketTag(stack, value);
        return true;
    }

    private static void setSocketTag(ItemStack stack, @Nullable Tag value) {
        if (value != null) {
            stack.getOrCreateTagElement(TAG_AFFIX_DATA).put(TAG_SOCKETS, value.copy());
        } else {
            CompoundTag afx = stack.getTagElement(TAG_AFFIX_DATA);
            if (afx != null) {
                afx.remove(TAG_SOCKETS);
                cleanupEmptyAffixData(stack);
            }
        }
    }

    public static boolean writeProfile(ItemStack stack, ApotheosisRuleData data) {
        if (stack == null || stack.isEmpty() || data == null) return false;
        if (data.gemItemMode || isGemItem(stack)) {
            return writeGemItemProfile(stack, data);
        }
        CompoundTag afx = stack.getOrCreateTagElement(TAG_AFFIX_DATA);
        String rarity = normalizeRarityId(data.rarityId);
        if (rarity.isEmpty()) {
            afx.remove(TAG_RARITY);
        } else {
            afx.putString(TAG_RARITY, rarity);
        }

        if (data.affixes == null || data.affixes.isEmpty()) {
            afx.remove(TAG_AFFIXES);
            if (rarity.isEmpty()) {
                afx.remove(TAG_NAME);
            }
        } else {
            CompoundTag affixTag = new CompoundTag();
            for (AffixEntry e : data.affixes) {
                if (e == null || e.affixId == null || e.affixId.isBlank()) continue;
                affixTag.putFloat(e.affixId.trim(), ApotheosisRuleData.clampLevel(e.level));
            }
            if (affixTag.isEmpty()) afx.remove(TAG_AFFIXES);
            else afx.put(TAG_AFFIXES, affixTag);
        }

        if (data.gems == null || data.gems.isEmpty()) {
            afx.remove(TAG_GEMS);
        } else {
            ListTag gemList = new ListTag();
            for (GemSlotEntry g : data.gems) {
                ItemStack gemStack = materializeGemStack(g);
                if (!gemStack.isEmpty()) {
                    gemStack.setCount(1);
                    ensureGemUuids(gemStack);
                    gemList.add(gemStack.save(new CompoundTag()));
                }
            }
            if (gemList.isEmpty()) afx.remove(TAG_GEMS);
            else afx.put(TAG_GEMS, gemList);
        }

        cleanupEmptyAffixData(stack);
        return true;
    }

    private static boolean writeGemItemProfile(ItemStack stack, ApotheosisRuleData data) {
        String gemId = ApotheosisRuleData.normalizeId(data.gemItemId);
        String rarityId = normalizeRarityId(data.rarityId);
        if (!gemId.isEmpty()) {
            stack.getOrCreateTag().putString(TAG_GEM, gemId);
        }
        if (!rarityId.isEmpty()) {
            stack.getOrCreateTagElement(TAG_AFFIX_DATA).putString(TAG_RARITY, rarityId);
        } else if (stack.hasTag()) {
            CompoundTag afx = stack.getTagElement(TAG_AFFIX_DATA);
            if (afx != null) afx.remove(TAG_RARITY);
        }
        if (isGemItem(stack)) normalizeStandaloneGemIdentity(stack.getTag(), stack.getCount());
        cleanupEmptyAffixData(stack);
        return true;
    }

    public static ItemStack materializeGemStack(@Nullable GemSlotEntry entry) {
        if (entry == null) return ItemStack.EMPTY;
        String gemId = ApotheosisRuleData.normalizeId(entry.gemId);
        String rarityId = normalizeRarityId(entry.rarityId);

        if (entry.rawStackSnbt != null && !entry.rawStackSnbt.isBlank()) {
            try {
                CompoundTag parsed = TagParser.parseTag(entry.rawStackSnbt);
                ItemStack restored = ItemStack.of(parsed);
                if (!restored.isEmpty()) {
                    restored.setCount(1);
                    if (!gemId.isEmpty()) {
                        restored.getOrCreateTag().putString(TAG_GEM, gemId);
                    }
                    if (!rarityId.isEmpty()) {
                        restored.getOrCreateTagElement(TAG_AFFIX_DATA).putString(TAG_RARITY, rarityId);
                    }
                    return restored;
                }
            } catch (Exception ignored) {
            }
        }
        return createGemStack(gemId, rarityId);
    }

    public static ItemStack createGemStack(@Nullable String gemId, @Nullable String rarityId) {
        String gid = ApotheosisRuleData.normalizeId(gemId);
        String rid = normalizeRarityId(rarityId);
        ensureReflection();
        if (apiReady && mGemRegCreateStack != null && !gid.isEmpty()) {
            Object gem = resolveGemObject(gid);
            Object rarity = resolveRarityObject(rid);
            if (gem != null) {
                if (rarity == null) rarity = getGemMaxRarityObject(gem);
                if (rarity != null) {
                    try {
                        rarity = clampGemRarityObject(gem, rarity);
                        Object created = mGemRegCreateStack.invoke(null, gem, rarity);
                        if (created instanceof ItemStack st && !st.isEmpty()) {
                            return st;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        // Fallback construction when registry is unavailable or in offline unit tests
        Item gemItem = null;
        try {
            ResourceLocation rl = ResourceLocation.tryParse(GEM_ITEM_ID);
            if (rl != null && ForgeRegistries.ITEMS != null) {
                gemItem = ForgeRegistries.ITEMS.getValue(rl);
            }
        } catch (Throwable ignored) {
        }
        if (gemItem == null) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(gemItem);
        if (!gid.isEmpty()) stack.getOrCreateTag().putString(TAG_GEM, gid);
        if (!rid.isEmpty()) stack.getOrCreateTagElement(TAG_AFFIX_DATA).putString(TAG_RARITY, rid);
        return stack;
    }

    /** Copy a portable profile without carrying the source item's gem modifier identities. */
    public static ApotheosisRuleData forPortablePreset(ApotheosisRuleData profile) {
        ApotheosisRuleData copy = profile.copy();
        for (GemSlotEntry entry : copy.gems) {
            if (entry.rawStackSnbt == null || entry.rawStackSnbt.isBlank()) continue;
            try {
                CompoundTag serializedGem = TagParser.parseTag(entry.rawStackSnbt);
                if (!serializedGem.contains("tag", Tag.TAG_COMPOUND)) continue;
                CompoundTag gemTag = serializedGem.getCompound("tag");
                if (!gemTag.contains(TAG_GEM_UUIDS)) continue;
                gemTag.remove(TAG_GEM_UUIDS);
                entry.rawStackSnbt = serializedGem.toString();
            } catch (Exception ignored) {
                // Materialization already ignores unparseable SNBT and uses the gem ID/rarity.
            }
        }
        return copy;
    }

    // Never copy one equipment modifier identity to every gem in a loose multi-item stack.
    static void normalizeStandaloneGemIdentity(@Nullable CompoundTag root, int count) {
        if (root != null && count > 1) root.remove(TAG_GEM_UUIDS);
    }

    private static void ensureGemUuids(ItemStack gemStack) {
        if (gemStack.isEmpty()) return;
        ensureReflection();
        if (mGemItemGetUUIDs != null) {
            try {
                mGemItemGetUUIDs.invoke(null, gemStack);
            } catch (Throwable ignored) {
            }
        }
    }

    public static CompoundTag readSocketSnapshot(ItemStack stack) {
        CompoundTag out = new CompoundTag();
        if (stack != null && stack.hasTag()) {
            CompoundTag afx = stack.getTagElement(TAG_AFFIX_DATA);
            if (afx != null && afx.contains(TAG_SOCKETS)) {
                Tag t = afx.get(TAG_SOCKETS);
                if (t != null) out.put(FIELD_SOCKETS, t.copy());
            }
        }
        return out;
    }

    public static boolean restoreSocketField(ItemStack stack, String field, @Nullable Tag original) {
        if (stack == null || stack.isEmpty() || !FIELD_SOCKETS.equals(field)) return false;
        int installed = readInstalledGemCount(stack);
        if (installed > 0 && previewEffectiveSockets(stack, original) < installed) return false;
        setSocketTag(stack, original);
        return true;
    }

    public static CompoundTag readProfileSnapshot(ItemStack stack) {
        CompoundTag out = new CompoundTag();
        if (stack == null || !stack.hasTag()) return out;
        CompoundTag root = stack.getTag();
        if (isGemItem(stack)) copyIfPresent(root, TAG_GEM_UUIDS, out, FIELD_GEM_UUIDS);
        if (root.contains(TAG_GEM)) {
            Tag gemTag = root.get(TAG_GEM);
            if (gemTag != null) out.put(FIELD_GEM, gemTag.copy());
        }
        CompoundTag afx = stack.getTagElement(TAG_AFFIX_DATA);
        if (afx != null) {
            copyIfPresent(afx, TAG_RARITY, out, FIELD_RARITY);
            copyIfPresent(afx, TAG_AFFIXES, out, FIELD_AFFIXES);
            copyIfPresent(afx, TAG_GEMS, out, FIELD_GEMS);
            copyIfPresent(afx, TAG_NAME, out, FIELD_NAME);
        }
        return out;
    }

    public static boolean restoreProfileField(ItemStack stack, String field, @Nullable Tag original) {
        if (stack == null || stack.isEmpty()) return false;
        if (FIELD_GEM.equals(field) || FIELD_GEM_UUIDS.equals(field)) {
            if (FIELD_GEM_UUIDS.equals(field) && !isGemItem(stack)) return false;
            String rootKey = FIELD_GEM.equals(field) ? TAG_GEM : TAG_GEM_UUIDS;
            restoreTag(original == null ? stack.getTag() : stack.getOrCreateTag(), rootKey, original);
            cleanupEmptyRootTag(stack);
            return true;
        }
        String nbtKey = switch (field) {
            case FIELD_RARITY -> TAG_RARITY;
            case FIELD_AFFIXES -> TAG_AFFIXES;
            case FIELD_GEMS -> TAG_GEMS;
            case FIELD_NAME -> TAG_NAME;
            default -> null;
        };
        if (nbtKey == null) return false;
        if (original == null) {
            CompoundTag afx = stack.getTagElement(TAG_AFFIX_DATA);
            if (afx != null) {
                afx.remove(nbtKey);
                cleanupEmptyAffixData(stack);
            }
        } else {
            stack.getOrCreateTagElement(TAG_AFFIX_DATA).put(nbtKey, original.copy());
        }
        return true;
    }

    static void restoreTag(@Nullable CompoundTag target, String key, @Nullable Tag original) {
        if (target == null) return;
        if (original == null) target.remove(key);
        else target.put(key, original.copy());
    }

    private static void copyIfPresent(CompoundTag src, String srcKey, CompoundTag dst, String dstKey) {
        if (src.contains(srcKey)) {
            Tag t = src.get(srcKey);
            if (t != null) dst.put(dstKey, t.copy());
        }
    }

    private static void cleanupEmptyAffixData(ItemStack stack) {
        if (!stack.hasTag()) return;
        CompoundTag root = stack.getTag();
        if (root.contains(TAG_AFFIX_DATA, Tag.TAG_COMPOUND) && root.getCompound(TAG_AFFIX_DATA).isEmpty()) {
            root.remove(TAG_AFFIX_DATA);
        }
        cleanupEmptyRootTag(stack);
    }

    private static void cleanupEmptyRootTag(ItemStack stack) {
        if (stack.hasTag() && stack.getTag().isEmpty()) {
            stack.setTag(null);
        }
    }

    // ===== Dynamic Registry Queries =====

    public static List<RarityInfo> getAllRarities() {
        ensureReflection();
        List<RarityInfo> out = new ArrayList<>();
        if (apiReady && rarityRegistryInst != null && mRarityGetOrdered != null) {
            try {
                Object raw = mRarityGetOrdered.invoke(rarityRegistryInst);
                if (raw instanceof Collection<?> holders) {
                    for (Object h : holders) {
                        RarityInfo info = rarityInfoFromHolder(h);
                        if (info != null) out.add(info);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (!out.isEmpty()) {
            out.sort(Comparator.comparingInt(RarityInfo::ordinal));
            return out;
        }
        return defaultFallbackRarities();
    }

    @Nullable
    public static RarityInfo getRarityInfo(@Nullable String rarityId) {
        String norm = normalizeRarityId(rarityId);
        if (norm.isEmpty()) return null;
        for (RarityInfo info : getAllRarities()) {
            if (info.id().equalsIgnoreCase(norm)) return info;
        }
        return new RarityInfo(norm, fallbackRarityName(norm), fallbackRarityColor(norm), 0);
    }

    public static String getRarityDisplayName(@Nullable String rarityId) {
        String norm = normalizeRarityId(rarityId);
        if (norm.isEmpty()) return "无稀有度";
        RarityInfo info = getRarityInfo(norm);
        return info != null ? info.displayName() : fallbackRarityName(norm);
    }

    public static int getRarityColor(@Nullable String rarityId) {
        RarityInfo info = getRarityInfo(rarityId);
        return info != null ? info.argb() : 0xFFC6BDB2;
    }

    public static List<RarityInfo> getSupportedRaritiesForGem(@Nullable String gemId) {
        List<RarityInfo> all = getAllRarities();
        if (gemId == null || gemId.isBlank()) return all;
        Object gem = resolveGemObject(gemId);
        if (gem == null) return all;
        RarityInfo min = rarityInfoFromObject(getGemMinRarityObject(gem));
        RarityInfo max = rarityInfoFromObject(getGemMaxRarityObject(gem));
        if (min == null || max == null) return all;
        List<RarityInfo> filtered = new ArrayList<>();
        for (RarityInfo r : all) {
            if (r.ordinal() >= min.ordinal() && r.ordinal() <= max.ordinal()) {
                filtered.add(r);
            }
        }
        return filtered.isEmpty() ? all : filtered;
    }

    public static String clampGemRarityId(@Nullable String gemId, @Nullable String rarityId) {
        List<RarityInfo> allowed = getSupportedRaritiesForGem(gemId);
        if (allowed.isEmpty()) return normalizeRarityId(rarityId);
        String norm = normalizeRarityId(rarityId);
        for (RarityInfo r : allowed) {
            if (r.id().equalsIgnoreCase(norm)) return r.id();
        }
        RarityInfo target = getRarityInfo(norm);
        if (target == null) return allowed.get(allowed.size() - 1).id();
        if (target.ordinal() <= allowed.get(0).ordinal()) return allowed.get(0).id();
        return allowed.get(allowed.size() - 1).id();
    }

    public static List<AffixInfo> getAllAffixes(ItemStack stack, @Nullable String currentRarityId) {
        ensureReflection();
        List<AffixInfo> out = new ArrayList<>();
        if (!apiReady || affixRegistryInst == null || mAffixRegGetValues == null) return out;
        Object cat = resolveLootCategory(stack);
        boolean hasCat = cat != null && !isNoneCategory(cat);
        List<RarityInfo> rarities = getAllRarities();
        Object curRarityObj = resolveRarityObject(currentRarityId);
        if (curRarityObj == null && !rarities.isEmpty()) {
            curRarityObj = resolveRarityObject(rarities.get(0).id());
        }

        try {
            Object raw = mAffixRegGetValues.invoke(affixRegistryInst);
            if (!(raw instanceof Collection<?> values)) return out;
            for (Object affix : values) {
                if (affix == null) continue;
                String id = invokeIdString(affix, mAffixGetId);
                if (id.isEmpty()) continue;
                String type = resolveAffixType(affix);
                if ("SOCKET".equals(type)) continue; // Sockets are managed directly via affix_data.sockets
                String ns = id.contains(":") ? id.substring(0, id.indexOf(':')) : MOD_ID;
                String typeLabel = affixTypeLabel(type);

                boolean compatRarity = false;
                boolean compatStack = false;
                String minRarityId = null;
                Object previewRarityObj = null;

                if (hasCat && mAffixCanApplyTo != null) {
                    if (curRarityObj != null) {
                        compatRarity = invokeCanApply(affix, stack, cat, curRarityObj);
                        if (compatRarity) previewRarityObj = curRarityObj;
                    }
                    for (RarityInfo r : rarities) {
                        Object rObj = resolveRarityObject(r.id());
                        if (rObj != null && invokeCanApply(affix, stack, cat, rObj)) {
                            compatStack = true;
                            if (minRarityId == null) minRarityId = r.id();
                            if (previewRarityObj == null) previewRarityObj = rObj;
                            break;
                        }
                    }
                }

                String name = resolveAffixName(affix, id);
                String desc = "";
                if (previewRarityObj != null && mAffixGetDescription != null) {
                    desc = invokeAffixDescription(affix, stack, previewRarityObj, 1.0f);
                }
                List<String> syns = buildAffixSynonyms(id, name, desc, typeLabel);
                out.add(new AffixInfo(id, name, desc, type, typeLabel, ns,
                        compatStack, compatRarity, minRarityId, syns));
            }
        } catch (Throwable ignored) {
        }

        out.sort(Comparator
                .comparing((AffixInfo a) -> !a.compatibleWithRarity())
                .thenComparing(a -> !a.compatibleWithStack())
                .thenComparing(AffixInfo::type)
                .thenComparing(AffixInfo::displayName));
        return out;
    }

    public static String getAffixDisplayName(@Nullable String affixId) {
        if (affixId == null || affixId.isBlank()) return "未知词条";
        ensureReflection();
        Object affix = resolveAffixObject(affixId);
        if (affix != null) return resolveAffixName(affix, affixId);
        return prettifyResourceId(affixId);
    }

    public static String getAffixType(@Nullable String affixId) {
        if (affixId == null || affixId.isBlank()) return TYPE_OTHER;
        ensureReflection();
        Object affix = resolveAffixObject(affixId);
        return affix != null ? resolveAffixType(affix) : TYPE_OTHER;
    }

    public static String getAffixEffectDescription(ItemStack stack, @Nullable String rarityId,
                                                   @Nullable String affixId, float level) {
        if (affixId == null || affixId.isBlank()) return "";
        ensureReflection();
        Object affix = resolveAffixObject(affixId);
        if (affix == null || mAffixGetDescription == null) return getAffixDisplayName(affixId);
        Object cat = resolveLootCategory(stack);
        Object rObj = resolveRarityObject(rarityId);
        if (rObj == null) {
            List<RarityInfo> all = getAllRarities();
            if (!all.isEmpty()) rObj = resolveRarityObject(all.get(0).id());
        }
        if (cat != null && !isNoneCategory(cat) && rObj != null && mAffixCanApplyTo != null) {
            if (!invokeCanApply(affix, stack, cat, rObj)) {
                // Find any supported rarity for preview fallback, but caller can check compatibility
                for (RarityInfo r : getAllRarities()) {
                    Object cand = resolveRarityObject(r.id());
                    if (cand != null && invokeCanApply(affix, stack, cat, cand)) {
                        String fallback = invokeAffixDescription(affix, stack, cand, level);
                        return fallback.isEmpty() ? resolveAffixName(affix, affixId) : fallback;
                    }
                }
                return resolveAffixName(affix, affixId);
            }
        }
        String desc = rObj != null ? invokeAffixDescription(affix, stack, rObj, level) : "";
        return desc.isEmpty() ? resolveAffixName(affix, affixId) : desc;
    }

    public static boolean isAffixActiveAtRarity(ItemStack stack, @Nullable String rarityId, @Nullable String affixId) {
        if (affixId == null || affixId.isBlank()) return false;
        ensureReflection();
        Object affix = resolveAffixObject(affixId);
        Object cat = resolveLootCategory(stack);
        if (affix == null || cat == null || isNoneCategory(cat) || mAffixCanApplyTo == null) return true;
        Object rObj = resolveRarityObject(rarityId);
        if (rObj == null) {
            List<RarityInfo> all = getAllRarities();
            if (!all.isEmpty()) rObj = resolveRarityObject(all.get(0).id());
        }
        return rObj == null || invokeCanApply(affix, stack, cat, rObj);
    }

    @Nullable
    public static String findMinSupportedRarityForAffix(ItemStack stack, @Nullable String affixId) {
        if (affixId == null || affixId.isBlank()) return null;
        ensureReflection();
        Object affix = resolveAffixObject(affixId);
        Object cat = resolveLootCategory(stack);
        if (affix == null || cat == null || isNoneCategory(cat) || mAffixCanApplyTo == null) return null;
        for (RarityInfo r : getAllRarities()) {
            Object rObj = resolveRarityObject(r.id());
            if (rObj != null && invokeCanApply(affix, stack, cat, rObj)) {
                return r.id();
            }
        }
        return null;
    }

    public static List<GemInfo> getAllGems(ItemStack targetStack, @Nullable String preferredRarityId) {
        ensureReflection();
        List<GemInfo> out = new ArrayList<>();
        if (!apiReady || gemRegistryInst == null || mGemRegGetValues == null) return out;
        boolean targetIsEquipment = !targetStack.isEmpty() && !isGemItem(targetStack) && supportsAffixEquipment(targetStack);

        try {
            Object raw = mGemRegGetValues.invoke(gemRegistryInst);
            if (!(raw instanceof Collection<?> gems)) return out;
            for (Object gem : gems) {
                if (gem == null) continue;
                String id = invokeIdString(gem, mGemGetId);
                if (id.isEmpty()) continue;
                String ns = id.contains(":") ? id.substring(0, id.indexOf(':')) : MOD_ID;
                boolean unique = mGemIsUnique != null && Boolean.TRUE.equals(invokeNoArg(gem, mGemIsUnique));
                RarityInfo minR = rarityInfoFromObject(getGemMinRarityObject(gem));
                RarityInfo maxR = rarityInfoFromObject(getGemMaxRarityObject(gem));
                String minId = minR != null ? minR.id() : "apotheosis:common";
                String maxId = maxR != null ? maxR.id() : "apotheosis:mythic";

                String chosenRarityId = (preferredRarityId != null && !preferredRarityId.isBlank())
                        ? clampGemRarityId(id, preferredRarityId)
                        : maxId;
                ItemStack previewStack = createGemStack(id, chosenRarityId);
                String baseName = resolveGemBaseName(id);
                String displayName = !previewStack.isEmpty() ? previewStack.getHoverName().getString() : baseName;

                boolean compat = !targetIsEquipment;
                String bonusPreview = "";
                if (targetIsEquipment && !previewStack.isEmpty()) {
                    Object chosenRarityObj = resolveRarityObject(chosenRarityId);
                    if (mGemIsValidIn != null && chosenRarityObj != null) {
                        try {
                            compat = Boolean.TRUE.equals(mGemIsValidIn.invoke(gem, targetStack, previewStack, chosenRarityObj));
                        } catch (Throwable ignored) {
                            compat = false;
                        }
                    }
                    if (compat) {
                        bonusPreview = getGemBonusDescription(targetStack, previewStack);
                    }
                }
                if (bonusPreview.isEmpty() && !previewStack.isEmpty()) {
                    bonusPreview = summarizeGemBonuses(gem, previewStack, chosenRarityId);
                }

                List<String> syns = new ArrayList<>();
                syns.add(id);
                syns.add(baseName);
                syns.add(displayName);
                if (!bonusPreview.isEmpty()) syns.add(bonusPreview);
                if (unique) syns.add("唯一 unique");
                out.add(new GemInfo(id, baseName, displayName, bonusPreview, unique,
                        minId, maxId, ns, compat, previewStack, syns));
            }
        } catch (Throwable ignored) {
        }

        out.sort(Comparator
                .comparing((GemInfo g) -> !g.compatibleWithStack())
                .thenComparing(GemInfo::baseName));
        return out;
    }

    public static String getGemDisplayName(@Nullable String gemId, @Nullable String rarityId) {
        ItemStack st = createGemStack(gemId, rarityId);
        if (!st.isEmpty()) return st.getHoverName().getString();
        String base = resolveGemBaseName(gemId);
        if (rarityId != null && !rarityId.isBlank()) {
            return getRarityDisplayName(rarityId) + " " + base;
        }
        return base;
    }

    public static String getGemBonusDescription(ItemStack targetEquipment, ItemStack gemStack) {
        if (targetEquipment == null || targetEquipment.isEmpty() || gemStack == null || gemStack.isEmpty()) return "";
        ensureReflection();
        if (apiReady && mGemInstSocketed != null && mGemInstIsValid != null && mGemInstBonusTooltip != null) {
            try {
                Object inst = mGemInstSocketed.invoke(null, targetEquipment, gemStack);
                if (inst != null && Boolean.TRUE.equals(mGemInstIsValid.invoke(inst))) {
                    Object comp = mGemInstBonusTooltip.invoke(inst);
                    if (comp instanceof Component c) {
                        return c.getString();
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return "";
    }

    public static List<String> getGemTooltipLines(ItemStack gemStack) {
        List<String> lines = new ArrayList<>();
        if (gemStack == null || gemStack.isEmpty()) return lines;
        ensureReflection();
        String gemId = gemStack.hasTag() ? gemStack.getTag().getString(TAG_GEM) : "";
        String rarityId = readRarityId(gemStack);
        Object gem = resolveGemObject(gemId);
        Object rObj = resolveRarityObject(rarityId);
        if (gem != null && rObj != null && mGemAddInfo != null) {
            try {
                rObj = clampGemRarityObject(gem, rObj);
                Consumer<Component> collector = c -> {
                    if (c != null) {
                        String s = c.getString();
                        if (s != null && !s.isBlank()) lines.add(s);
                    }
                };
                mGemAddInfo.invoke(gem, gemStack, rObj, collector);
            } catch (Throwable ignored) {
            }
        }
        return lines;
    }

    public static boolean isGemUnique(@Nullable String gemId) {
        Object gem = resolveGemObject(gemId);
        return gem != null && mGemIsUnique != null && Boolean.TRUE.equals(invokeNoArg(gem, mGemIsUnique));
    }

    // ===== Internal reflection helpers =====

    private static boolean isNoneCategory(Object cat) {
        try {
            return mCatIsNone != null && Boolean.TRUE.equals(mCatIsNone.invoke(cat));
        } catch (Throwable ignored) {
            return true;
        }
    }

    @Nullable
    private static Object resolveRarityObject(@Nullable String rarityId) {
        String norm = normalizeRarityId(rarityId);
        if (norm.isEmpty() || rarityRegistryInst == null) return null;
        try {
            Object holder = null;
            ResourceLocation rl = ResourceLocation.tryParse(norm);
            if (rl != null && mRarityHolder != null) {
                holder = mRarityHolder.invoke(rarityRegistryInst, rl);
            } else if (mRarityByLegacy != null) {
                holder = mRarityByLegacy.invoke(null, norm);
            }
            return unwrapHolder(holder);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static Object resolveAffixObject(@Nullable String affixId) {
        if (affixId == null || affixId.isBlank() || affixRegistryInst == null || mAffixRegHolder == null) return null;
        ResourceLocation rl = ResourceLocation.tryParse(affixId.trim());
        if (rl == null) return null;
        try {
            return unwrapHolder(mAffixRegHolder.invoke(affixRegistryInst, rl));
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static Object resolveGemObject(@Nullable String gemId) {
        if (gemId == null || gemId.isBlank() || gemRegistryInst == null || mGemRegHolder == null) return null;
        ResourceLocation rl = ResourceLocation.tryParse(gemId.trim());
        if (rl == null) return null;
        try {
            return unwrapHolder(mGemRegHolder.invoke(gemRegistryInst, rl));
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static Object unwrapHolder(@Nullable Object holder) {
        if (holder == null || mHolderIsBound == null || mHolderGet == null) return null;
        try {
            if (!Boolean.TRUE.equals(mHolderIsBound.invoke(holder))) return null;
            return mHolderGet.invoke(holder);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static RarityInfo rarityInfoFromHolder(@Nullable Object holder) {
        if (holder == null || mHolderIsBound == null || mHolderGet == null || mHolderGetId == null) return null;
        try {
            if (!Boolean.TRUE.equals(mHolderIsBound.invoke(holder))) return null;
            Object rl = mHolderGetId.invoke(holder);
            Object rarity = mHolderGet.invoke(holder);
            if (rl == null || rarity == null) return null;
            return buildRarityInfo(rl.toString(), rarity);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static RarityInfo rarityInfoFromObject(@Nullable Object rarity) {
        if (rarity == null) return null;
        for (RarityInfo info : getAllRarities()) {
            Object obj = resolveRarityObject(info.id());
            if (obj == rarity) return info;
        }
        return null;
    }

    private static RarityInfo buildRarityInfo(String id, Object rarity) {
        int color = fallbackRarityColor(id);
        int ord = 0;
        String name = fallbackRarityName(id);
        try {
            if (mRarityGetColor != null) {
                Object tc = mRarityGetColor.invoke(rarity);
                if (tc instanceof TextColor textColor) color = textColor.getValue();
            }
            if (mRarityOrdinal != null) {
                Object o = mRarityOrdinal.invoke(rarity);
                if (o instanceof Integer n) ord = n;
            }
            if (mRarityToComponent != null) {
                Object c = mRarityToComponent.invoke(rarity);
                if (c instanceof Component comp) {
                    String s = comp.getString();
                    if (s != null && !s.isBlank() && !s.startsWith("rarity.")) {
                        name = s;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return new RarityInfo(id, name, color, ord);
    }

    @Nullable
    private static Object getGemMinRarityObject(Object gem) {
        return invokeNoArg(gem, mGemGetMinRarity);
    }

    @Nullable
    private static Object getGemMaxRarityObject(Object gem) {
        return invokeNoArg(gem, mGemGetMaxRarity);
    }

    private static Object clampGemRarityObject(Object gem, Object rarity) {
        if (mGemClamp == null) return rarity;
        try {
            Object clamped = mGemClamp.invoke(gem, rarity);
            return clamped != null ? clamped : rarity;
        } catch (Throwable ignored) {
            return rarity;
        }
    }

    private static boolean invokeCanApply(Object affix, ItemStack stack, Object cat, Object rarity) {
        try {
            return Boolean.TRUE.equals(mAffixCanApplyTo.invoke(affix, stack, cat, rarity));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String invokeAffixDescription(Object affix, ItemStack stack, Object rarity, float level) {
        try {
            Object comp = mAffixGetDescription.invoke(affix, stack, rarity, ApotheosisRuleData.clampLevel(level));
            if (comp instanceof Component c) {
                String s = c.getString();
                if (s != null && !s.isBlank() && !s.startsWith("affix.")) return s;
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static String resolveAffixType(Object affix) {
        if (mAffixGetType == null) return TYPE_OTHER;
        try {
            Object t = mAffixGetType.invoke(affix);
            if (t instanceof Enum<?> e) {
                return e.name();
            }
        } catch (Throwable ignored) {
        }
        return TYPE_OTHER;
    }

    public static String affixTypeLabel(String type) {
        if (type == null) return "其他";
        return switch (type.toUpperCase(Locale.ROOT)) {
            case TYPE_STAT -> "属性";
            case TYPE_ABILITY -> "能力";
            case TYPE_POTION -> "药水";
            case TYPE_DURABILITY -> "耐久";
            case "ANCIENT" -> "远古";
            default -> "特效";
        };
    }

    private static String resolveAffixName(Object affix, String id) {
        if (mAffixGetName != null) {
            try {
                Object c = mAffixGetName.invoke(affix, true);
                if (c instanceof Component comp) {
                    String s = comp.getString();
                    if (s != null && !s.isBlank() && !s.startsWith("affix.")) return s;
                }
            } catch (Throwable ignored) {
            }
        }
        return prettifyResourceId(id);
    }

    private static String resolveGemBaseName(@Nullable String gemId) {
        if (gemId == null || gemId.isBlank()) return "未知宝石";
        String key = "item.apotheosis.gem." + gemId.trim();
        try {
            String tr = Component.translatable(key).getString();
            if (tr != null && !tr.isBlank() && !tr.equals(key)) return tr;
        } catch (Throwable ignored) {
        }
        return prettifyResourceId(gemId);
    }

    private static String summarizeGemBonuses(Object gem, ItemStack gemStack, String rarityId) {
        if (mGemAddInfo == null) return "";
        Object rObj = resolveRarityObject(rarityId);
        if (rObj == null) return "";
        List<String> bonusLines = new ArrayList<>();
        try {
            rObj = clampGemRarityObject(gem, rObj);
            Consumer<Component> collector = c -> {
                if (c == null) return;
                String s = c.getString();
                if (s != null && s.contains(":")) {
                    bonusLines.add(s.replace("• ", "").trim());
                }
            };
            mGemAddInfo.invoke(gem, gemStack, rObj, collector);
        } catch (Throwable ignored) {
        }
        return bonusLines.isEmpty() ? "" : bonusLines.get(0);
    }

    private static String invokeIdString(Object obj, @Nullable Method getter) {
        if (getter == null) return "";
        try {
            Object rl = getter.invoke(obj);
            return rl != null ? rl.toString() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    @Nullable
    private static Object invokeNoArg(Object obj, @Nullable Method m) {
        if (m == null) return null;
        try {
            return m.invoke(obj);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static List<String> buildAffixSynonyms(String id, String name, String desc, String typeLabel) {
        Set<String> syns = new LinkedHashSet<>();
        syns.add(id);
        syns.add(name);
        syns.add(typeLabel);
        if (!desc.isBlank()) syns.add(desc);
        String low = id.toLowerCase(Locale.ROOT);
        if (low.contains("crit")) syns.add("暴击");
        if (low.contains("damage") || low.contains("sharp") || low.contains("violent")) syns.add("伤害 攻击");
        if (low.contains("armor") || low.contains("tough") || low.contains("protect")) syns.add("护甲 防御 韧性");
        if (low.contains("health") || low.contains("life")) syns.add("生命 血量 吸血");
        if (low.contains("speed") || low.contains("haste") || low.contains("swift")) syns.add("速度 移速 攻速 挖掘");
        if (low.contains("reach")) syns.add("距离 手长");
        if (low.contains("durable")) syns.add("耐久 耐用");
        if (low.contains("cleav") || low.contains("radial")) syns.add("范围 横扫 群攻");
        if (low.contains("execut")) syns.add("斩杀 处决");
        if (low.contains("telepath")) syns.add("隔空 磁吸 掉落物");
        return new ArrayList<>(syns);
    }

    private static List<RarityInfo> defaultFallbackRarities() {
        return List.of(
                new RarityInfo("apotheosis:common", "普通", 0x808080, 0),
                new RarityInfo("apotheosis:uncommon", "罕见", 0x33FF33, 1),
                new RarityInfo("apotheosis:rare", "稀有", 0x5555FF, 2),
                new RarityInfo("apotheosis:epic", "史诗", 0xBB00BB, 3),
                new RarityInfo("apotheosis:mythic", "神话", 0xED7014, 4),
                new RarityInfo("apotheosis:ancient", "远古", 0xF5B942, 5)
        );
    }

    private static String fallbackRarityName(String id) {
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        return switch (path.toLowerCase(Locale.ROOT)) {
            case "common" -> "普通";
            case "uncommon" -> "罕见";
            case "rare" -> "稀有";
            case "epic" -> "史诗";
            case "mythic" -> "神话";
            case "ancient" -> "远古";
            default -> prettifyResourceId(id);
        };
    }

    private static int fallbackRarityColor(String id) {
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        return switch (path.toLowerCase(Locale.ROOT)) {
            case "common" -> 0xA8A8A8;
            case "uncommon" -> 0x4CE64C;
            case "rare" -> 0x6A8BFF;
            case "epic" -> 0xC860F0;
            case "mythic" -> 0xF08834;
            case "ancient" -> 0xF5C84C;
            default -> 0xC6BDB2;
        };
    }

    private static String friendlyCategoryName(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "sword" -> "剑";
            case "heavy_weapon" -> "重武器";
            case "bow" -> "弓";
            case "crossbow" -> "弩";
            case "trident" -> "三叉戟";
            case "pickaxe" -> "镐";
            case "shovel" -> "铲";
            case "shield" -> "盾牌";
            case "helmet" -> "头盔";
            case "chestplate" -> "胸甲";
            case "leggings" -> "护腿";
            case "boots" -> "靴子";
            default -> name;
        };
    }

    private static String prettifyResourceId(String id) {
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        if (path.contains("/")) path = path.substring(path.lastIndexOf('/') + 1);
        return path.replace('_', ' ');
    }
}
