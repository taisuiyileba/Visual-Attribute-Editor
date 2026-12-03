package com.vae.engine;

import com.vae.model.AttributeOperationMode;
import com.vae.model.SlotTarget;
import net.minecraft.world.entity.EquipmentSlot;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Deterministic UUID generator preventing duplicate stacking / stale attribute leaks.
 * Reuses vanilla BASE_ATTACK_DAMAGE_UUID and BASE_ATTACK_SPEED_UUID for mainhand weapons
 * so Minecraft renders native green final-value tooltips instead of awkward blue offsets.
 */
public final class DeterministicUuid {
    public static final UUID BASE_ATTACK_DAMAGE_UUID = UUID.fromString("CB3F55D3-645C-4F38-A497-9C13A33DB5CF");
    public static final UUID BASE_ATTACK_SPEED_UUID = UUID.fromString("FA233E1C-4180-4865-B01B-BCCE9785ACA3");

    private DeterministicUuid() {
    }

    public static UUID forReplacement(String itemId, SlotTarget slot, String attributeId, AttributeOperationMode op) {
        if (slot != null && slot.isVanilla() && slot.toEquipmentSlot() == EquipmentSlot.MAINHAND
                && op == AttributeOperationMode.ADDITION) {
            if ("minecraft:generic.attack_damage".equals(attributeId)) {
                return BASE_ATTACK_DAMAGE_UUID;
            }
            if ("minecraft:generic.attack_speed".equals(attributeId)) {
                return BASE_ATTACK_SPEED_UUID;
            }
        }
        String seed = "vae:replace|" + itemId + "|" + (slot != null ? slot.getId() : "") + "|" + attributeId + "|" + op.name();
        return UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }

    public static UUID forAddition(String itemId, SlotTarget slot, String attributeId, AttributeOperationMode op, int index, String customUuid) {
        if (customUuid != null && !customUuid.isBlank()) {
            try {
                return UUID.fromString(customUuid.trim());
            } catch (IllegalArgumentException ignored) {
            }
        }
        String seed = "vae:add|" + itemId + "|" + (slot != null ? slot.getId() : "") + "|" + attributeId + "|" + op.name() + "|" + index;
        return UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }
}
