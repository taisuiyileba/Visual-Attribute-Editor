package com.vae.client.ui;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.vae.VisualAttributeEditor;
import com.vae.config.VaeConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL30;

import java.io.IOException;

@Mod.EventBusSubscriber(modid = VisualAttributeEditor.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class VaeBackgroundBlur implements AutoCloseable {
    private static ShaderInstance shader;
    private TextureTarget capture;
    private TextureTarget horizontal;
    private boolean failed;

    @SubscribeEvent
    public static void registerShader(RegisterShadersEvent event) {
        shader = null;
        try {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(VisualAttributeEditor.MOD_ID, "background_blur");
            event.registerShader(new ShaderInstance(event.getResourceProvider(), id, DefaultVertexFormat.POSITION_TEX),
                    loaded -> shader = loaded);
        } catch (IOException error) {
            VisualAttributeEditor.LOGGER.warn("Could not load the editor background blur shader", error);
        }
    }

    boolean render(GuiGraphics graphics) {
        ShaderInstance blur = shader;
        if (failed || blur == null || !VaeConfig.CLIENT.backgroundBlur.get()) return false;
        RenderTarget scene = Minecraft.getInstance().getMainRenderTarget();
        if (scene.frameBufferId <= 0 || scene.viewWidth < 2 || scene.viewHeight < 2) return false;
        graphics.flush();
        try {
            // Keep the two filter passes below 540 px high, even on a high-DPI display.
            int reduction = Math.max(2, (scene.viewHeight + 539) / 540);
            int width = Math.max(1, scene.viewWidth / reduction);
            int height = Math.max(1, scene.viewHeight / reduction);
            prepareTargets(width, height);

            // Copy color only so the scene's depth buffer remains available to other GUI rendering.
            blitColor(scene, capture);
            RenderSystem.disableDepthTest();
            drawPass(blur, capture, horizontal, 1f / width, 0);
            drawPass(blur, horizontal, capture, 0, 1f / height);
            blitColor(capture, scene);
            return true;
        } catch (RuntimeException error) {
            failed = true;
            close();
            VisualAttributeEditor.LOGGER.warn("Editor background blur failed. Using the contrast overlay instead.", error);
            return false;
        } finally {
            scene.bindWrite(true);
            RenderSystem.enableDepthTest();
        }
    }

    private void prepareTargets(int width, int height) {
        if (capture != null && capture.viewWidth == width && capture.viewHeight == height) return;
        close();
        capture = new TextureTarget(width, height, false, Minecraft.ON_OSX);
        capture.setFilterMode(GL30.GL_LINEAR);
        horizontal = new TextureTarget(width, height, false, Minecraft.ON_OSX);
        horizontal.setFilterMode(GL30.GL_LINEAR);
    }

    private static void blitColor(RenderTarget source, RenderTarget target) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, source.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, target.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, source.viewWidth, source.viewHeight,
                0, 0, target.viewWidth, target.viewHeight, GL30.GL_COLOR_BUFFER_BIT, GL30.GL_LINEAR);
    }

    private static void drawPass(ShaderInstance blur, RenderTarget source, RenderTarget target, float dx, float dy) {
        target.bindWrite(true);
        blur.setSampler("Scene", source.getColorTextureId());
        blur.safeGetUniform("TexelStep").set(dx, dy);
        blur.apply();
        try {
            BufferBuilder quad = Tesselator.getInstance().getBuilder();
            quad.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            quad.vertex(-1, -1, 0).uv(0, 0).endVertex();
            quad.vertex(1, -1, 0).uv(1, 0).endVertex();
            quad.vertex(1, 1, 0).uv(1, 1).endVertex();
            quad.vertex(-1, 1, 0).uv(0, 1).endVertex();
            BufferUploader.draw(quad.end());
        } finally {
            blur.clear();
        }
    }

    @Override
    public void close() {
        if (capture != null) {
            capture.destroyBuffers();
            capture = null;
        }
        if (horizontal != null) {
            horizontal.destroyBuffers();
            horizontal = null;
        }
    }
}
