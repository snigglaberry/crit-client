package dev.crit.client.fx;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.crit.client.modules.CustomTotemModule.Style;
import java.util.ArrayList;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import org.joml.Vector3f;

public final class TotemRendererChecks {
    public static void run() {
        // Distinct poses catch accidental overrides and left/right swaps from resource packs.
        var none = ItemTransform.NO_TRANSFORM;
        var left = new ItemTransform(new Vector3f(0, 90, -25), new Vector3f(), new Vector3f(0.6f));
        var right = new ItemTransform(new Vector3f(0, -90, 25), new Vector3f(), new Vector3f(0.7f));
        var base = new ModelRenderProperties(false, null,
                new ItemTransforms(none, none, left, right, none, none, none, none, none));
        for (Style style : Style.values()) {
            var transforms = TotemRenderer.properties(style, base).transforms();
            if (!left.equals(transforms.firstPersonLeftHand()) || !right.equals(transforms.firstPersonRightHand()))
                throw new AssertionError(style + " must use the totem's first-person transforms");
        }
        checkMiniMe(false);
        checkMiniMe(true);
    }

    private static void checkMiniMe(boolean slim) {
        var strips = new ArrayList<ModelPart.Cube>();
        TotemRenderer.miniMe(slim).visit(new PoseStack(), (pose, path, index, cube) -> strips.add(cube));
        if (strips.isEmpty()) throw new AssertionError("Missing Mini Me geometry");
        for (var strip : strips) {
            if (strip.minZ != -0.5f || strip.maxZ != 0.5f || strip.polygons.length != 6)
                throw new AssertionError("Mini Me needs a one-pixel body with front, back and edges");
            for (var face : strip.polygons) {
                for (var vertex : face.vertices()) {
                    if (face.normal().x() != 0 && vertex.u() * 64 % 1 != 0.5f
                            || face.normal().y() != 0 && vertex.v() * 64 % 1 != 0.5f)
                        throw new AssertionError("Edges must sample inside the skin texel");
                }
            }
        }
    }
}
