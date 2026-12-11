package com.vae.client.ui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

/**
 * Dual-style UI icons:
 * - Basic UI controls & utility actions (save, import/export, search, chevrons, etc.) use crisp vector polylines.
 * - Game-content icons (gems, crowns, enchant/spell sparkles, mana bolt, spell link, equipment, backpack,
 *   item library, single-item cube, global-items globe) use hand-crafted 1:1 logical pixel art with 3-tone shading.
 */
enum VaeIcon {
    // ===== Basic UI & Utility Icons (Vector Style) =====
    EDIT(4,16, 4,20, 8,20, 20,8, 16,4, 4,16, -1, 13,7, 17,11),
    CHART(4,4, 4,20, 20,20, -1, 8,16, 8,12, -1, 13,16, 13,8, -1, 18,16, 18,5),
    LAYERS(3,8, 12,3, 21,8, 12,13, 3,8, -1, 3,12, 12,17, 21,12, -1, 3,16, 12,21, 21,16),
    SEARCH(16,10, 15,6, 12,4, 8,4, 5,6, 4,10, 5,14, 8,16, 12,16, 15,14, 16,10, -1, 15,15, 21,21),
    SAVE(4,4, 17,4, 20,7, 20,20, 4,20, 4,4, -1, 8,4, 8,9, 16,9, 16,4, -1, 8,20, 8,14, 16,14, 16,20),
    UNDO(10,4, 4,10, 10,16, -1, 4,10, 16,10, 19,12, 20,15, 20,19),
    REDO(14,4, 20,10, 14,16, -1, 20,10, 8,10, 5,12, 4,15, 4,19),
    CLOSE(5,5, 19,19, -1, 19,5, 5,19),
    ADD(12,5, 12,19, -1, 5,12, 19,12),
    MINUS(5,12, 19,12),
    COPY(8,8, 20,8, 20,20, 8,20, 8,8, -1, 4,16, 4,4, 16,4),
    DATA(9,5, 6,5, 6,10, 3,12, 6,14, 6,19, 9,19, -1, 15,5, 18,5, 18,10, 21,12, 18,14, 18,19, 15,19),
    CHECK(4,12, 9,17, 20,6),
    WARNING(12,3, 22,20, 2,20, 12,3, -1, 12,9, 12,13, -1, 12,16, 12,17),
    TRASH(5,7, 19,7, -1, 9,7, 9,4, 15,4, 15,7, -1, 7,7, 8,20, 16,20, 17,7, -1, 10,11, 10,16, -1, 14,11, 14,16),
    RESET(4,11, 7,6, 12,4, 17,6, 20,11, 18,17, 13,20, 7,19, -1, 4,5, 4,11, 10,11),
    CHEVRON_DOWN(6,9, 12,15, 18,9),
    CHEVRON_UP(6,15, 12,9, 18,15),
    CHEVRON_RIGHT(9,6, 15,12, 9,18),
    CHEVRON_LEFT(15,6, 9,12, 15,18),
    ARROW_UP(12,19, 12,5, -1, 7,10, 12,5, 17,10),
    ARROW_DOWN(12,5, 12,19, -1, 7,14, 12,19, 17,14),
    SWAP(4,8, 19,8, -1, 15,4, 19,8, 15,12, -1, 20,16, 5,16, -1, 9,12, 5,16, 9,20),
    BOOKMARK(6,4, 18,4, 18,20, 12,15, 6,20, 6,4),
    FILTER(4,5, 20,5, 14,12, 14,19, 10,17, 10,12, 4,5),
    EYE(3,12, 7,7, 12,6, 17,7, 21,12, 17,17, 12,18, 7,17, 3,12, -1, 12,9, 15,12, 12,15, 9,12, 12,9),
    EYE_OFF(4,4, 20,20, -1, 3,12, 7,7, 12,6, 17,7, 21,12, -1, 7,17, 12,18, 17,17),
    LOCK(6,11, 18,11, 18,20, 6,20, 6,11, -1, 8,11, 8,7, 10,5, 14,5, 16,7, 16,11, -1, 12,14, 12,17),
    WHEEL(12,3, 18,6, 21,12, 18,18, 12,21, 6,18, 3,12, 6,6, 12,3, -1, 12,9, 15,12, 12,15, 9,12, 12,9, -1, 12,3, 12,9, -1, 12,15, 12,21, -1, 3,12, 9,12, -1, 15,12, 21,12),
    CLOCK(12,3, 18,6, 21,12, 18,18, 12,21, 6,18, 3,12, 6,6, 12,3, -1, 12,7, 12,12, 16,14),
    DOWNLOAD(12,4, 12,15, -1, 8,11, 12,15, 16,11, -1, 5,16, 5,19, 19,19, 19,16),
    UPLOAD(12,15, 12,4, -1, 8,8, 12,4, 16,8, -1, 5,16, 5,19, 19,19, 19,16),
    SLIDERS(4,7, 9,7, -1, 13,7, 20,7, -1, 11,5, 11,9, -1, 4,17, 13,17, -1, 17,17, 20,17, -1, 15,15, 15,19),

    // ===== In-Game Content Icons (Pixel-Art Style) =====
    LIBRARY(
            ".+++.....",
            "+#+#####.",
            "#++++++#o",
            "########o",
            "#oooooo#o",
            "#oooooo#o",
            "#oooooo#o",
            "########o"
    ),
    BOLT(
            "....##.",
            "...+#+.",
            "..+#+..",
            ".+#+##.",
            "+#+++#.",
            "...+#..",
            "..+#...",
            ".##....",
            ".#....."
    ),
    GLOBE(
            "..#####..",
            ".#.ooo.#.",
            "#.o.o.o.#",
            "#.o.o.o.#",
            "#ooooooo#",
            "#.o.o.o.#",
            "#.o.o.o.#",
            ".#.ooo.#.",
            "..#####.."
    ),
    CUBE(
            "...+++...",
            ".+++++++.",
            "+++++++++",
            "###+++ooo",
            "####+oooo",
            "####+oooo",
            "####+oooo",
            ".###+ooo.",
            "...###..."
    ),
    BACKPACK(
            "...###...",
            "..#...#..",
            ".#######.",
            "#+++++++#",
            "##o###o##",
            "#..#.#..#",
            "#ooooooo#",
            "#o#+++#o#",
            ".#######."
    ),
    SPARKLE(
            "....o....",
            "....#....",
            "...+#+...",
            "..+#+##..",
            "o##+++##o",
            "..##+#+..",
            "...+#+...",
            "....#....",
            "....o...."
    ),
    LINK(
            "....####.",
            "...#...+#",
            "...#....#",
            "...#.+..#",
            ".####.##.",
            "#..+.#...",
            "#....#...",
            "#+...#...",
            ".####...."
    ),
    EQUIP(
            ".#######.",
            "#+++##oo#",
            "#++###oo#",
            "#++###oo#",
            "#++###oo#",
            ".#+###o#.",
            "..#+##o..",
            "...###...",
            "....#...."
    ),
    CROWN(
            "....+....",
            "#..+#+..#",
            "##+#+#+##",
            "#+++++++#",
            "#+#o#o#+#",
            "#ooooooo#",
            "#########"
    ),
    GEM(
            "..#####..",
            ".#+++##o.",
            "#++###+o#",
            "#+####oo#",
            ".#+##oo#.",
            "..##oo#..",
            "...#o#...",
            "....#...."
    );

    private final int[] path;
    private final float centerX;
    private final float centerY;
    private final float spanX;

    private final String[] pixelRows;
    private final int pixelWidth;
    private final int pixelHeight;

    VaeIcon(int... path) {
        this.path = path;
        this.pixelRows = null;
        this.pixelWidth = 0;
        this.pixelHeight = 0;
        float minX = 24f, maxX = 0f, minY = 24f, maxY = 0f;
        for (int i = 0; i < path.length;) {
            if (path[i] == -1) {
                i++;
                continue;
            }
            float px = path[i++];
            float py = path[i++];
            if (px < minX) minX = px;
            if (px > maxX) maxX = px;
            if (py < minY) minY = py;
            if (py > maxY) maxY = py;
        }
        this.centerX = (minX + maxX) * 0.5f;
        this.centerY = (minY + maxY) * 0.5f;
        this.spanX = Math.max(4f, maxX - minX + 2.0f);
    }

    VaeIcon(String... rows) {
        this.path = null;
        this.centerX = 0f;
        this.centerY = 0f;
        this.spanX = 0f;
        this.pixelRows = rows;
        this.pixelHeight = rows.length;
        int maxW = 0;
        for (String r : rows) {
            if (r.length() > maxW) maxW = r.length();
        }
        this.pixelWidth = maxW;
    }

    boolean isPixelArt() {
        return pixelRows != null;
    }

    private int pixelScale(float size) {
        return size >= 16f ? Math.max(1, Math.round(size / 9f)) : 1;
    }

    /** Visual glyph width (excluding empty padding) for optical icon+label centering. */
    float visualWidth(float size) {
        if (pixelRows != null) {
            return pixelWidth * pixelScale(size);
        }
        if (this == ADD || this == MINUS) {
            return size * 0.68f;
        }
        return spanX * (size / 24f);
    }

    void draw(GuiGraphics graphics, int x, int y, int size, int color) {
        drawCentered(graphics, x + size * 0.5f, y + size * 0.5f, (float) size, color);
    }

    /** Draws the icon with its true visual bounding box centered at (cx, cy). */
    void drawCentered(GuiGraphics graphics, float cx, float cy, float size, int color) {
        if (pixelRows != null) {
            drawPixelArtCentered(graphics, cx, cy, size, color);
        } else {
            drawVectorCentered(graphics, cx, cy, size, color);
        }
    }

    private void drawPixelArtCentered(GuiGraphics graphics, float cx, float cy, float size, int color) {
        int a = (color >>> 24) & 0xFF;
        if (a == 0) return;

        int scale = pixelScale(size);
        int startX = Math.round(cx - pixelWidth * scale * 0.5f);
        int startY = Math.round(cy - pixelHeight * scale * 0.5f);

        int r = (color >>> 16) & 0xFF;
        int g = (color >>> 8) & 0xFF;
        int b = color & 0xFF;
        int lum = (r * 77 + g * 150 + b * 29) >> 8;

        int mainColor = color;
        int lightColor;
        int shadeColor;
        if (lum < 72) {
            int lr = Math.min(255, r + 32);
            int lg = Math.min(255, g + 28);
            int lb = Math.min(255, b + 24);
            lightColor = (a << 24) | (lr << 16) | (lg << 8) | lb;
            shadeColor = (Math.max(1, (a * 145) / 255) << 24) | (r << 16) | (g << 8) | b;
        } else {
            int lr = Math.min(255, r + ((255 - r) * 42) / 100);
            int lg = Math.min(255, g + ((255 - g) * 42) / 100);
            int lb = Math.min(255, b + ((255 - b) * 42) / 100);
            lightColor = (a << 24) | (lr << 16) | (lg << 8) | lb;

            int sr = (r * 64) / 100;
            int sg = (g * 64) / 100;
            int sb = (b * 64) / 100;
            shadeColor = (a << 24) | (sr << 16) | (sg << 8) | sb;
        }

        VertexConsumer vertices = graphics.bufferSource().getBuffer(RenderType.gui());
        Matrix4f pose = graphics.pose().last().pose();

        for (int row = 0; row < pixelHeight; row++) {
            String line = pixelRows[row];
            int len = line.length();
            int col = 0;
            while (col < len) {
                char token = line.charAt(col);
                if (token == '.' || token == ' ') {
                    col++;
                    continue;
                }
                int runEnd = col + 1;
                while (runEnd < len && line.charAt(runEnd) == token) {
                    runEnd++;
                }
                int colColor = switch (token) {
                    case '+' -> lightColor;
                    case 'o' -> shadeColor;
                    default -> mainColor;
                };
                float x0 = startX + col * scale;
                float y0 = startY + row * scale;
                float x1 = startX + runEnd * scale;
                float y1 = y0 + scale;
                emitQuad(vertices, pose, x0, y0, x1, y1, colColor);
                col = runEnd;
            }
        }
        graphics.flush();
    }

    private void drawVectorCentered(GuiGraphics graphics, float cx, float cy, float size, int color) {
        VertexConsumer vertices = graphics.bufferSource().getBuffer(RenderType.gui());
        Matrix4f pose = graphics.pose().last().pose();

        // Axis-aligned symmetric quads for + and - guarantee 100% balanced arms and centering
        if (this == ADD || this == MINUS) {
            float halfLen = size * 0.34f;
            float halfThick = Math.max(0.55f, size * 0.065f);
            emitQuad(vertices, pose, cx - halfLen, cy - halfThick, cx + halfLen, cy + halfThick, color);
            if (this == ADD) {
                emitQuad(vertices, pose, cx - halfThick, cy - halfLen, cx + halfThick, cy - halfThick, color);
                emitQuad(vertices, pose, cx - halfThick, cy + halfThick, cx + halfThick, cy + halfLen, color);
            }
            graphics.flush();
            return;
        }

        float scale = size / 24f;
        float originX = cx - centerX * scale;
        float originY = cy - centerY * scale;
        float previousX = 0;
        float previousY = 0;
        boolean hasPrevious = false;
        for (int i = 0; i < path.length;) {
            if (path[i] == -1) {
                hasPrevious = false;
                i++;
                continue;
            }
            float nextX = originX + path[i++] * scale;
            float nextY = originY + path[i++] * scale;
            if (hasPrevious) {
                float dx = nextX - previousX;
                float dy = nextY - previousY;
                float len = (float) Math.hypot(dx, dy);
                if (len > 0.0001f) {
                    float stroke = 0.95f * scale / len;
                    float ox = dy * stroke;
                    float oy = dx * stroke;
                    vertices.vertex(pose, previousX - ox, previousY + oy, 0).color(color).endVertex();
                    vertices.vertex(pose, nextX - ox, nextY + oy, 0).color(color).endVertex();
                    vertices.vertex(pose, nextX + ox, nextY - oy, 0).color(color).endVertex();
                    vertices.vertex(pose, previousX + ox, previousY - oy, 0).color(color).endVertex();
                }
            }
            previousX = nextX;
            previousY = nextY;
            hasPrevious = true;
        }
        graphics.flush();
    }

    private static void emitQuad(VertexConsumer vertices, Matrix4f pose,
                                 float x0, float y0, float x1, float y1, int color) {
        vertices.vertex(pose, x0, y1, 0).color(color).endVertex();
        vertices.vertex(pose, x1, y1, 0).color(color).endVertex();
        vertices.vertex(pose, x1, y0, 0).color(color).endVertex();
        vertices.vertex(pose, x0, y0, 0).color(color).endVertex();
    }
}
