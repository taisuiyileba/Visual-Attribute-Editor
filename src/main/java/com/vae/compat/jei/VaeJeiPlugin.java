package com.vae.compat.jei;

import com.vae.VisualAttributeEditor;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.Objects;

@JeiPlugin
public class VaeJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = Objects.requireNonNull(ResourceLocation.tryBuild(VisualAttributeEditor.MOD_ID, "jei_plugin"));

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        JeiBridge.setHoveredSupplier(() -> {
            ItemStack fromList = jeiRuntime.getIngredientListOverlay().getIngredientUnderMouse(VanillaTypes.ITEM_STACK);
            if (fromList != null && !fromList.isEmpty()) {
                return fromList;
            }
            ItemStack fromBookmarks = jeiRuntime.getBookmarkOverlay().getIngredientUnderMouse(VanillaTypes.ITEM_STACK);
            return fromBookmarks != null ? fromBookmarks : ItemStack.EMPTY;
        });
    }
}
