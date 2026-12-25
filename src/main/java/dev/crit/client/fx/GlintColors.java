package dev.crit.client.fx;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuSampler;
import dev.crit.client.CritClient;
import dev.crit.client.modules.Modules;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** Recolours the resource pack's glint pattern while leaving vanilla's animation and rendering intact. */
public final class GlintColors {
    private record Entry(GpuTexture source, int color, DynamicTexture tinted) {}
    private static final Map<Identifier, Entry> CACHE = new HashMap<>();
    private static boolean failed;

    private static final class TintedTexture extends DynamicTexture {
        TintedTexture(NativeImage image, GpuSampler sourceSampler) {
            super(() -> "Crit coloured enchantment glint", image);
            sampler = sourceSampler;
        }
    }

    public static boolean isGlint(Identifier id) {
        return id.getNamespace().equals("minecraft") && (id.getPath().equals("textures/misc/enchanted_glint_item.png")
                || id.getPath().equals("textures/misc/enchanted_glint_armor.png"));
    }

    public static AbstractTexture texture(Identifier id, AbstractTexture original) {
        if (!Modules.ENCHANTMENT_GLINT.enabled() || failed || original == null) return original;
        int rgb = Modules.ENCHANTMENT_GLINT.color();
        Entry cached = CACHE.get(id);
        if (cached != null && cached.source == original.getTexture() && cached.color == rgb) return cached.tinted;
        try (var stream = Minecraft.getInstance().getResourceManager().open(id)) {
            NativeImage image = NativeImage.read(stream);
            try {
                for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                    image.setPixel(x, y, recolor(image.getPixel(x, y), rgb));
                }
                DynamicTexture tinted = new TintedTexture(image, original.getSampler());
                CACHE.put(id, new Entry(original.getTexture(), rgb, tinted));
                if (cached != null) cached.tinted.close();
                return tinted;
            } catch (Exception e) {
                image.close();
                throw e;
            }
        } catch (Exception e) {
            failed = true;
            CritClient.LOG.error("Could not recolour enchantment glint; using vanilla for this session", e);
            return original;
        }
    }

    public static int recolor(int argb, int rgb) {
        int brightness = Math.max((argb >>> 16) & 255, Math.max((argb >>> 8) & 255, argb & 255));
        return (argb & 0xFF000000) | ((((rgb >>> 16) & 255) * brightness / 255) << 16)
                | ((((rgb >>> 8) & 255) * brightness / 255) << 8) | ((rgb & 255) * brightness / 255);
    }

    public static void close() {
        CACHE.values().forEach(entry -> entry.tinted.close());
        CACHE.clear();
    }

    private GlintColors() {}
}
