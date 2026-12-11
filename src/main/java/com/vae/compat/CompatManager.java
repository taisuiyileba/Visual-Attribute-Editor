package com.vae.compat;

import com.vae.compat.apotheosis.ApotheosisCompatAdapter;
import com.vae.compat.curios.CuriosBridge;
import com.vae.compat.enchantment.EnchantmentCompatAdapter;
import com.vae.compat.irons.IronsSpellbooksCompatAdapter;
import com.vae.compat.slashblade.SlashBladeCompatAdapter;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registry of all NBT/Capability compatibility adapters and soft-dependency bridges.
 */
public final class CompatManager {
    private static final CompatManager INSTANCE = new CompatManager();
    private final Map<String, INbtCompatAdapter> adapters = new LinkedHashMap<>();

    private CompatManager() {
        registerAdapter(new VanillaNbtCompatAdapter());
        registerAdapter(new EnchantmentCompatAdapter());
        registerAdapter(new IronsSpellbooksCompatAdapter());
        registerAdapter(new SlashBladeCompatAdapter());
        registerAdapter(new ApotheosisCompatAdapter());
    }

    public static CompatManager getInstance() {
        return INSTANCE;
    }

    public void init() {
        CuriosBridge.init();
    }

    public void registerAdapter(INbtCompatAdapter adapter) {
        adapters.put(adapter.getAdapterId(), adapter);
    }

    @Nullable
    public INbtCompatAdapter getAdapter(String adapterId) {
        return adapters.get(adapterId);
    }

    @Nullable
    public NbtPropertyDef findPropertyDef(String adapterId, String propertyKey) {
        INbtCompatAdapter adapter = getAdapter(adapterId);
        return adapter != null && propertyKey != null ? adapter.findPropertyDef(propertyKey) : null;
    }

    public boolean isInstanceOnly(String adapterId, String propertyKey) {
        INbtCompatAdapter adapter = getAdapter(adapterId);
        return adapter != null && propertyKey != null && adapter.isInstanceOnly(propertyKey);
    }

    public List<INbtCompatAdapter> getActiveAdapters() {
        List<INbtCompatAdapter> active = new ArrayList<>();
        for (INbtCompatAdapter adapter : adapters.values()) {
            if (adapter.isAvailable()) {
                active.add(adapter);
            }
        }
        return active;
    }

    public List<INbtCompatAdapter> getAdaptersForStack(ItemStack stack) {
        List<INbtCompatAdapter> matched = new ArrayList<>();
        if (stack.isEmpty()) return matched;
        for (INbtCompatAdapter adapter : adapters.values()) {
            if (adapter.isAvailable() && adapter.supportsStack(stack)) {
                matched.add(adapter);
            }
        }
        return matched;
    }

    public boolean hasSpecialModAdapter(Item item) {
        for (INbtCompatAdapter adapter : adapters.values()) {
            if (!VanillaNbtCompatAdapter.ADAPTER_ID.equals(adapter.getAdapterId())
                    && adapter.isAvailable() && adapter.supportsItem(item)) {
                return true;
            }
        }
        return false;
    }
}
