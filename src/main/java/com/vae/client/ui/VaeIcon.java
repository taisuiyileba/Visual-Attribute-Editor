package com.vae.client.ui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

/** Small, theme-colored line icons in a shared 24-unit coordinate system. */
enum VaeIcon {
    EDIT(4,16, 4,20, 8,20, 20,8, 16,4, 4,16, -1, 13,7, 17,11),
    LIBRARY(3,5, 10,5, 12,8, 21,8, 21,19, 3,19, 3,5),
    CHART(4,4, 4,20, 21,20, -1, 8,16, 8,12, -1, 13,16, 13,8, -1, 18,16, 18,5),
    LAYERS(3,8, 12,3, 21,8, 12,13, 3,8, -1, 3,12, 12,17, 21,12, -1, 3,16, 12,21, 21,16),
    SEARCH(16,10, 15,6, 12,4, 8,4, 5,6, 4,10, 5,14, 8,16, 12,16, 15,14, 16,10, -1, 15,15, 21,21),
    SAVE(4,4, 17,4, 20,7, 20,20, 4,20, 4,4, -1, 8,4, 8,9, 16,9, 16,4, -1, 8,20, 8,14, 16,14, 16,20),
    UNDO(10,4, 4,10, 10,16, -1, 4,10, 16,10, 19,12, 20,15, 20,19),
    REDO(14,4, 20,10, 14,16, -1, 20,10, 8,10, 5,12, 4,15, 4,19),
    CLOSE(5,5, 19,19, -1, 19,5, 5,19),
    ADD(12,5, 12,19, -1, 5,12, 19,12),
    MINUS(5,12, 19,12),
    MORE(5,12, 6,12, -1, 11,12, 12,12, -1, 17,12, 18,12),
    COPY(8,8, 20,8, 20,20, 8,20, 8,8, -1, 4,16, 4,4, 16,4),
    DATA(9,5, 6,5, 6,10, 3,12, 6,14, 6,19, 9,19, -1, 15,5, 18,5, 18,10, 21,12, 18,14, 18,19, 15,19),
    CHECK(4,12, 9,17, 20,6),
    WARNING(12,3, 22,20, 2,20, 12,3, -1, 12,9, 12,13, -1, 12,16, 12,17),
    TRASH(5,7, 19,7, -1, 9,7, 9,4, 15,4, 15,7, -1, 7,7, 8,20, 16,20, 17,7, -1, 10,11, 10,16, -1, 14,11, 14,16),
    RESET(4,11, 7,6, 12,4, 17,6, 20,11, 18,17, 13,20, 7,19, -1, 4,5, 4,11, 10,11),
    CHEVRON_DOWN(6,9, 12,15, 18,9),
    BOLT(14,2, 6,13, 12,13, 10,22, 18,11, 12,11, 14,2);

    private final int[] path;

    VaeIcon(int... path) {
        this.path = path;
    }

    void draw(GuiGraphics graphics, int x, int y, int size, int color) {
        VertexConsumer vertices = graphics.bufferSource().getBuffer(RenderType.gui());
        Matrix4f pose = graphics.pose().last().pose();
        float scale = size / 24f;
        float previousX = 0;
        float previousY = 0;
        boolean hasPrevious = false;
        for (int i = 0; i < path.length;) {
            if (path[i] == -1) {
                hasPrevious = false;
                i++;
                continue;
            }
            float nextX = x + path[i++] * scale;
            float nextY = y + path[i++] * scale;
            if (hasPrevious) {
                float dx = nextX - previousX;
                float dy = nextY - previousY;
                float stroke = 0.95f * scale / (float) Math.hypot(dx, dy);
                float ox = dy * stroke;
                float oy = dx * stroke;
                vertices.vertex(pose, previousX - ox, previousY + oy, 0).color(color).endVertex();
                vertices.vertex(pose, nextX - ox, nextY + oy, 0).color(color).endVertex();
                vertices.vertex(pose, nextX + ox, nextY - oy, 0).color(color).endVertex();
                vertices.vertex(pose, previousX + ox, previousY - oy, 0).color(color).endVertex();
            }
            previousX = nextX;
            previousY = nextY;
            hasPrevious = true;
        }
        graphics.flush();
    }
}
