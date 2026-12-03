package com.vae.client.ui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.vae.VisualAttributeEditor;
import com.vae.config.VaeConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Uses a system font atlas when available, with Minecraft's renderer for missing glyphs. */
final class VaeSmoothFont {
    private static final String SYSTEM_FONT = "Microsoft YaHei";
    private static final float EM = 9f;
    private static final float BASELINE = 8f;
    private static final int PAGE_SIZE = 1024;
    private static final int PADDING = 2;
    private static final FontRenderContext METRICS = new FontRenderContext(null, true, true);
    private static final VaeSmoothFont INSTANCE = new VaeSmoothFont();

    @Nullable
    private final Font primary = findSystemFont();
    private final Map<Integer, Float> advances = new HashMap<>();
    private final Map<Integer, Glyph> glyphs = new HashMap<>();
    private final List<AtlasPage> pages = new ArrayList<>();
    private Font rasterPrimary;
    private int pixelSize;
    private float rasterScale;
    private boolean linearFilter;

    static VaeSmoothFont getInstance() {
        return INSTANCE;
    }

    @Nullable
    private static Font findSystemFont() {
        try {
            Font font = new Font(SYSTEM_FONT, Font.PLAIN, (int) EM);
            // Java substitutes Dialog when a requested family is unavailable.
            return SYSTEM_FONT.equalsIgnoreCase(font.getFamily(Locale.ROOT)) ? font : null;
        } catch (InternalError | LinkageError error) {
            VisualAttributeEditor.LOGGER.warn("Could not access system fonts, using Minecraft's font", error);
            return null;
        }
    }

    void prepare(float physicalScale) {
        if (primary == null) return;
        int target = Math.max(12, Math.min(54, Math.round(EM * physicalScale)));
        boolean filter = VaeConfig.CLIENT.useSmoothFont.get();
        if (target == pixelSize && filter == linearFilter) return;
        for (AtlasPage page : pages) Minecraft.getInstance().getTextureManager().release(page.location);
        pages.clear();
        glyphs.clear();
        pixelSize = target;
        rasterScale = pixelSize / EM;
        linearFilter = filter;
        rasterPrimary = primary.deriveFont((float) pixelSize);
    }

    int width(String text) {
        if (text == null || text.isEmpty()) return 0;
        float width = 0;
        for (int i = 0; i < text.length();) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '§' && i < text.length()) i++;
            else width += advance(cp);
        }
        return (int) Math.ceil(width);
    }

    int literalWidth(String text) {
        return (int) Math.ceil(text.codePoints().mapToDouble(this::advance).sum());
    }

    String fitLiteral(String text, int width, boolean reverse) {
        float used = 0;
        int end = reverse ? text.length() : 0;
        while (reverse ? end > 0 : end < text.length()) {
            int cp = reverse ? text.codePointBefore(end) : text.codePointAt(end);
            used += advance(cp);
            if (used > width) break;
            end += (reverse ? -1 : 1) * Character.charCount(cp);
        }
        return reverse ? text.substring(end) : text.substring(0, end);
    }

    String trimToWidth(String text, int maxWidth) {
        if (text == null || maxWidth <= 0) return "";
        if (width(text) <= maxWidth) return text;
        float available = maxWidth - advance('…');
        if (available < 0) return "";
        float used = 0;
        int end = 0;
        while (end < text.length()) {
            int cp = text.codePointAt(end);
            if (cp == '§' && end + 1 < text.length()) {
                end += 2;
                continue;
            }
            used += advance(cp);
            if (used > available) break;
            end += Character.charCount(cp);
        }
        return text.substring(0, end) + "…";
    }

    private float advance(int cp) {
        if (Character.isISOControl(cp)) return 0;
        if (usesSystemFont(cp)) return systemAdvance(cp);
        return Minecraft.getInstance().font.getSplitter().stringWidth(FormattedCharSequence.codepoint(cp, Style.EMPTY));
    }

    private boolean usesSystemFont(int cp) {
        return primary != null && primary.canDisplay(cp);
    }

    private float systemAdvance(int cp) {
        return advances.computeIfAbsent(cp, key -> (float) primary.getStringBounds(Character.toString(key), METRICS).getWidth());
    }

    void draw(GuiGraphics graphics, String text, float x, float y, int color) {
        if (text == null || text.isEmpty()) return;
        drawStyled(formatted(text), x, y, color, graphics.pose().last().pose(), graphics.bufferSource());
    }

    int drawStyled(FormattedCharSequence text, float x, float y, int color, Matrix4f pose, MultiBufferSource buffers) {
        var minecraftFont = Minecraft.getInstance().font;
        int alpha = (color & 0xFF000000) == 0 ? 0xFF000000 : color & 0xFF000000;
        if (primary == null) {
            FormattedCharSequence vanillaText = sink -> text.accept((index, style, cp) ->
                    Character.isISOControl(cp) || sink.accept(index, Style.EMPTY.withColor(style.getColor()), cp));
            drawVanilla(minecraftFont, vanillaText, x, y, alpha | (color & 0xFFFFFF), pose, buffers);
            return (int) Math.ceil(x + minecraftFont.getSplitter().stringWidth(vanillaText));
        }

        if (pixelSize == 0) prepare((float) Minecraft.getInstance().getWindow().getGuiScale());
        text.accept((index, style, cp) -> {
            if (!Character.isISOControl(cp) && usesSystemFont(cp)) glyphs.computeIfAbsent(cp, this::bake);
            return true;
        });
        for (AtlasPage page : pages) page.upload();

        float[] pen = {x};
        text.accept((index, style, cp) -> {
            if (Character.isISOControl(cp)) return true;
            int tint = alpha | (style.getColor() == null ? color & 0xFFFFFF : style.getColor().getValue());
            Glyph glyph = glyphs.get(cp);
            if (glyph != null) {
                if (glyph.page() != null) drawGlyph(glyph, pose, buffers, pen[0], y + BASELINE, tint);
                pen[0] += systemAdvance(cp);
            } else {
                FormattedCharSequence fallback = FormattedCharSequence.codepoint(cp, Style.EMPTY);
                drawVanilla(minecraftFont, fallback, pen[0], y, tint, pose, buffers);
                pen[0] += minecraftFont.getSplitter().stringWidth(fallback);
            }
            return true;
        });
        return (int) Math.ceil(pen[0]);
    }

    private static void drawVanilla(net.minecraft.client.gui.Font font, FormattedCharSequence text, float x, float y,
                                    int color, Matrix4f pose, MultiBufferSource buffers) {
        font.drawInBatch(text, x, y, color, false, pose, buffers,
                net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
    }

    private FormattedCharSequence formatted(String text) {
        return sink -> {
            Style style = Style.EMPTY;
            for (int i = 0; i < text.length();) {
                int cp = text.codePointAt(i);
                int next = i + Character.charCount(cp);
                if (cp == '§' && next < text.length()) {
                    ChatFormatting formatting = ChatFormatting.getByCode(Character.toLowerCase(text.charAt(next++)));
                    if (formatting == ChatFormatting.RESET) style = Style.EMPTY;
                    else if (formatting != null && formatting.isColor()) style = style.withColor(formatting);
                } else if (!sink.accept(i, style, cp)) {
                    return false;
                }
                i = next;
            }
            return true;
        };
    }

    private Glyph bake(int cp) {
        char[] chars = Character.toChars(cp);
        GlyphVector vector = rasterPrimary.layoutGlyphVector(METRICS, chars, 0, chars.length, Font.LAYOUT_LEFT_TO_RIGHT);
        Rectangle bounds = vector.getPixelBounds(METRICS, 0, 0);
        if (bounds.isEmpty()) return new Glyph(null, 0, 0, 0, 0, 0, 0);

        AtlasPage page = pages.isEmpty() ? null : pages.get(pages.size() - 1);
        if (page == null || !page.reserve(bounds.width, bounds.height)) {
            page = new AtlasPage(pages.size(), linearFilter);
            pages.add(page);
            if (!page.reserve(bounds.width, bounds.height)) throw new IllegalStateException("Oversized UI glyph");
        }
        BufferedImage bitmap = new BufferedImage(bounds.width, bounds.height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = bitmap.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            graphics.setColor(Color.WHITE);
            graphics.drawGlyphVector(vector, -bounds.x, -bounds.y);
        } finally {
            graphics.dispose();
        }
        int x = page.x;
        int y = page.y;
        page.write(bitmap);
        return new Glyph(page, x, y, bounds.width, bounds.height, bounds.x, bounds.y);
    }

    private void drawGlyph(Glyph glyph, Matrix4f pose, MultiBufferSource buffers, float pen, float baseline, int color) {
        float scale = 1f / rasterScale;
        float x0 = pen + glyph.left() * scale;
        float y0 = baseline + glyph.top() * scale;
        float x1 = x0 + glyph.width() * scale;
        float y1 = y0 + glyph.height() * scale;
        float u0 = (float) glyph.x() / PAGE_SIZE;
        float v0 = (float) glyph.y() / PAGE_SIZE;
        float u1 = (float) (glyph.x() + glyph.width()) / PAGE_SIZE;
        float v1 = (float) (glyph.y() + glyph.height()) / PAGE_SIZE;
        VertexConsumer out = buffers.getBuffer(glyph.page().layer);
        out.vertex(pose, x0, y1, 0).color(color).uv(u0, v1).endVertex();
        out.vertex(pose, x1, y1, 0).color(color).uv(u1, v1).endVertex();
        out.vertex(pose, x1, y0, 0).color(color).uv(u1, v0).endVertex();
        out.vertex(pose, x0, y0, 0).color(color).uv(u0, v0).endVertex();
    }

    private record Glyph(AtlasPage page, int x, int y, int width, int height, int left, int top) {}

    private static final class AtlasPage {
        final ResourceLocation location;
        final RenderType layer;
        final NativeImage pixels = new NativeImage(PAGE_SIZE, PAGE_SIZE, true);
        final DynamicTexture texture;
        final boolean linear;
        int x = PADDING;
        int y = PADDING;
        int rowHeight;
        Rectangle dirty;

        AtlasPage(int index, boolean linear) {
            this.linear = linear;
            location = ResourceLocation.fromNamespaceAndPath(VisualAttributeEditor.MOD_ID, "ui_glyphs/" + index);
            pixels.fillRect(0, 0, PAGE_SIZE, PAGE_SIZE, 0x00FFFFFF);
            texture = new DynamicTexture(pixels);
            Minecraft.getInstance().getTextureManager().register(location, texture);
            layer = GlyphLayer.create(location, linear);
        }

        boolean reserve(int width, int height) {
            if (x + width + PADDING > PAGE_SIZE) {
                x = PADDING;
                y += rowHeight + PADDING;
                rowHeight = 0;
            }
            return x + width + PADDING <= PAGE_SIZE && y + height + PADDING <= PAGE_SIZE;
        }

        void write(BufferedImage bitmap) {
            int width = bitmap.getWidth();
            int height = bitmap.getHeight();
            for (int dy = 0; dy < height; dy++) {
                for (int dx = 0; dx < width; dx++) {
                    pixels.setPixelRGBA(x + dx, y + dy, (bitmap.getRGB(dx, dy) & 0xFF000000) | 0xFFFFFF);
                }
            }
            Rectangle area = new Rectangle(x, y, width, height);
            dirty = dirty == null ? area : dirty.union(area);
            x += width + PADDING;
            rowHeight = Math.max(rowHeight, height);
        }

        void upload() {
            if (dirty == null) return;
            texture.bind();
            pixels.upload(0, dirty.x, dirty.y, dirty.x, dirty.y, dirty.width, dirty.height, linear, false, false, false);
            dirty = null;
        }
    }

    private static final class GlyphLayer extends RenderStateShard {
        private GlyphLayer() {
            super("vae_ui_glyphs", () -> {}, () -> {});
        }

        static RenderType create(ResourceLocation texture, boolean linear) {
            return RenderType.create("vae_ui_glyphs", DefaultVertexFormat.POSITION_COLOR_TEX, VertexFormat.Mode.QUADS,
                    16384, false, false, RenderType.CompositeState.builder()
                            .setShaderState(POSITION_COLOR_TEX_SHADER)
                            .setTextureState(new TextureStateShard(texture, linear, false))
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                            .setCullState(NO_CULL)
                            .setDepthTestState(NO_DEPTH_TEST)
                            .setWriteMaskState(COLOR_WRITE)
                            .createCompositeState(false));
        }
    }
}
