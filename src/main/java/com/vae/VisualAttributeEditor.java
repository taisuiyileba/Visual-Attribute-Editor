package com.vae;

import com.mojang.logging.LogUtils;
import com.vae.compat.CompatManager;
import com.vae.config.ForgeConfigPaths;
import com.vae.config.VaeConfig;
import com.vae.engine.RuleStorageManager;
import com.vae.network.VaeNetwork;
import com.vae.semantics.AttributeSemanticRegistry;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.nio.file.Path;

@Mod(VisualAttributeEditor.MOD_ID)
public class VisualAttributeEditor {
    public static final String MOD_ID = "vae";
    public static final Logger LOGGER = LogUtils.getLogger();

    public VisualAttributeEditor() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModLoadingContext context = ModLoadingContext.get();
        Path configRoot = FMLPaths.CONFIGDIR.get();
        context.registerConfig(ModConfig.Type.COMMON, VaeConfig.COMMON_SPEC,
                ForgeConfigPaths.select(configRoot, MOD_ID + "-common.toml", LOGGER));
        if (FMLEnvironment.dist == Dist.CLIENT) {
            context.registerConfig(ModConfig.Type.CLIENT, VaeConfig.CLIENT_SPEC,
                    ForgeConfigPaths.select(configRoot, MOD_ID + "-client.toml", LOGGER));
        }

        modBus.addListener(this::onCommonSetup);

        VaeNetwork.register();
        CompatManager.getInstance().init();
    }

    private void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            AttributeSemanticRegistry.getInstance().loadBundledResource();
            AttributeSemanticRegistry.getInstance().loadExternalOverrides(RuleStorageManager.getGlobalDir());
            LOGGER.info("Visual Attribute Editor initialized ({} built-in attribute semantics loaded).",
                    AttributeSemanticRegistry.getInstance().getAllKnown().size());
        });
    }
}
