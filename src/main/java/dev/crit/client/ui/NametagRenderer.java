package dev.crit.client.ui;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.crit.client.modules.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.LightCoordsUtil;

/** Player nametags using the game's billboard transform and depth-tested text. */
public final class NametagRenderer {
    public static void submit(EntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                              CameraRenderState camera, int vanillaOffset) {
        if (state.nameTagAttachment == null || state.nameTag == null) return;
        var module = Modules.CUSTOM_NAMETAG;
        pose.pushPose();
        pose.translate(0, module.offset() * EntityRenderer.NAMETAG_SCALE, 0);
        if (state.scoreText != null) {
            line(state.scoreText, state, pose, collector, camera, vanillaOffset);
            pose.translate(0, 9 * 1.15f * EntityRenderer.NAMETAG_SCALE, 0);
        }
        line(state.nameTag, state, pose, collector, camera, vanillaOffset);
        pose.popPose();
    }

    private static void line(Component label, EntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                             CameraRenderState camera, int offset) {
        TextAppearance style = Modules.CUSTOM_NAMETAG.appearance();
        Component text = style.smooth() ? UiFonts.smooth(label) : label;
        int width = Minecraft.getInstance().font.width(text);
        float left = -width / 2f;
        pose.pushPose();
        var attachment = state.nameTagAttachment;
        pose.translate(attachment.x, attachment.y + 0.5, attachment.z);
        pose.mulPose(camera.orientation);
        pose.scale(EntityRenderer.NAMETAG_SCALE, -EntityRenderer.NAMETAG_SCALE, EntityRenderer.NAMETAG_SCALE);
        int background = style.backgroundArgb();
        int radius = style.radius();
        int light = state.lightCoords;
        if ((background >>> 24) != 0) {
            collector.submitCustomGeometry(pose, RenderTypes.textBackground(), (transform, vertices) ->
                    background(vertices, transform, left - 3, offset - 2, width + 6, 12, radius, background, light));
        }
        var glyphs = text.getVisualOrderText();
        if (!state.isDiscrete) {
            collector.submitText(pose, left, offset, glyphs, false, Font.DisplayMode.SEE_THROUGH,
                    state.lightCoords, 0x80FFFFFF, 0, 0);
        }
        collector.submitText(pose, left, offset, glyphs, false, Font.DisplayMode.NORMAL,
                LightCoordsUtil.lightCoordsWithEmission(state.lightCoords, 2), state.isDiscrete ? 0x80FFFFFF : 0xFFFFFFFF, 0, 0);
        pose.popPose();
    }

    private static void background(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float w, float h,
                                   float radius, int color, int light) {
        float r = Math.min(radius, Math.min(w, h) / 2);
        if (r == 0) {
            quad(vertices, pose, x, x + w, y, x, x + w, y + h, color, light);
            return;
        }
        quad(vertices, pose, x, x + w, y + r, x, x + w, y + h - r, color, light);
        // Trapezoids follow circular arcs, with no overlapping translucent faces.
        for (int i = 0; i < 12; i++) {
            float a = r * i / 12, b = r * (i + 1) / 12;
            float insetA = r - (float) Math.sqrt(r * r - (r - a) * (r - a));
            float insetB = r - (float) Math.sqrt(r * r - (r - b) * (r - b));
            quad(vertices, pose, x + insetA, x + w - insetA, y + a,
                    x + insetB, x + w - insetB, y + b, color, light);
            quad(vertices, pose, x + insetB, x + w - insetB, y + h - b,
                    x + insetA, x + w - insetA, y + h - a, color, light);
        }
    }

    private static void quad(VertexConsumer v, PoseStack.Pose pose, float leftTop, float rightTop, float top,
                             float leftBottom, float rightBottom, float bottom, int color, int light) {
        if (bottom <= top) return;
        v.addVertex(pose, leftTop, top, -0.01f).setColor(color).setLight(light);
        v.addVertex(pose, leftBottom, bottom, -0.01f).setColor(color).setLight(light);
        v.addVertex(pose, rightBottom, bottom, -0.01f).setColor(color).setLight(light);
        v.addVertex(pose, rightTop, top, -0.01f).setColor(color).setLight(light);
    }

    private NametagRenderer() {}
}
