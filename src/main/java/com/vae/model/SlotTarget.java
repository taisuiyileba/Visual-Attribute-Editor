package com.vae.model;

import net.minecraft.world.entity.EquipmentSlot;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Canonical slot target supporting both vanilla EquipmentSlot and Curios slot identifiers.
 * Examples: "vanilla:mainhand", "vanilla:chest", "curios:ring", "curios:spellbook"
 */
public final class SlotTarget {
    public static final String PREFIX_VANILLA = "vanilla:";
    public static final String PREFIX_CURIOS = "curios:";
    public static final String AUTO = "AUTO";

    private static final Map<String, String> CURIO_ZH_NAMES = Map.ofEntries(
            Map.entry("ring", "饰品·戒指"),
            Map.entry("necklace", "饰品·项链"),
            Map.entry("charm", "饰品·护符"),
            Map.entry("back", "饰品·背部/披风"),
            Map.entry("belt", "饰品·腰带"),
            Map.entry("bracelet", "饰品·手镯"),
            Map.entry("hands", "饰品·手套"),
            Map.entry("head", "饰品·头饰"),
            Map.entry("body", "饰品·躯干"),
            Map.entry("feet", "饰品·脚部"),
            Map.entry("curio", "饰品·通用槽"),
            Map.entry("spellbook", "饰品·法术书槽"),
            Map.entry("quiver", "饰品·箭袋"),
            Map.entry("sheath", "饰品·刀鞘")
    );

    private final String id;

    private SlotTarget(String id) {
        this.id = id;
    }

    public static SlotTarget ofVanilla(EquipmentSlot slot) {
        return new SlotTarget(PREFIX_VANILLA + slot.getName());
    }

    public static SlotTarget ofCurio(String curioSlotId) {
        return new SlotTarget(PREFIX_CURIOS + curioSlotId.toLowerCase(Locale.ROOT));
    }

    public static SlotTarget parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return ofVanilla(EquipmentSlot.MAINHAND);
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        if (trimmed.startsWith(PREFIX_VANILLA) || trimmed.startsWith(PREFIX_CURIOS)) {
            return new SlotTarget(trimmed);
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getName().equalsIgnoreCase(trimmed)) {
                return ofVanilla(slot);
            }
        }
        return ofCurio(trimmed);
    }

    public String getId() {
        return id;
    }

    public boolean isVanilla() {
        return id.startsWith(PREFIX_VANILLA);
    }

    public boolean isCurio() {
        return id.startsWith(PREFIX_CURIOS);
    }

    @Nullable
    public EquipmentSlot toEquipmentSlot() {
        if (!isVanilla()) return null;
        String name = id.substring(PREFIX_VANILLA.length());
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getName().equalsIgnoreCase(name)) {
                return slot;
            }
        }
        return null;
    }

    @Nullable
    public String getCurioSlotId() {
        if (!isCurio()) return null;
        return id.substring(PREFIX_CURIOS.length());
    }

    public String getDisplayName() {
        if (isVanilla()) {
            EquipmentSlot slot = toEquipmentSlot();
            if (slot == null) return id;
            return switch (slot) {
                case MAINHAND -> "主手";
                case OFFHAND -> "副手";
                case HEAD -> "头部 (头盔)";
                case CHEST -> "胸部 (胸甲)";
                case LEGS -> "腿部 (护腿)";
                case FEET -> "脚部 (靴子)";
            };
        }
        String curioId = getCurioSlotId();
        if (curioId == null) return id;
        return CURIO_ZH_NAMES.getOrDefault(curioId, "饰品·" + curioId);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SlotTarget that)) return false;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return id;
    }
}
