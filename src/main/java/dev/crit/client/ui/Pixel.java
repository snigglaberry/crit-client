package dev.crit.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Little 9x9 pixel pictures drawn with fills, in the same style as the Crit logo. Module icons are PNG files, see drawIcon. */
public final class Pixel {
    /** The Crit crosshair: G = green, W = off-white. */
    public static final String[] LOGO = {
            "....G....", "....G....", "....G....", "...WGW...", "GGGGWGGGG", "...WGW...", "....G....", "....G....", "....G...."};

    /** The keys tab icon (the Key Overlay module's own icon is a PNG file). */
    public static final String[] KEYS = {
            ".........", "XXXXXXXXX", "X.X.X.X.X", "XXXXXXXXX", "X.X.X.X.X", "XXXXXXXXX", "X.XXXXX.X", "XXXXXXXXX", "........."};
    public static final String[] SKINS = {
            "...XXX...", "...XXX...", "...XXX...", ".XXXXXXX.", ".X.XXX.X.", ".X.XXX.X.", "...X.X...", "...X.X...", "...X.X..."};
    public static final String[] ACCOUNTS = {
            "...XXX...", "..X...X..", "..X...X..", "...XXX...", ".........", ".XXXXXXX.", "XXXXXXXXX", "XXXXXXXXX", "XXXXXXXXX"};
    public static final String[] STORE = {
            "....X....", "....X....", "....X....", "..XXXXX..", "...XXX...", "....X....", ".........", "X.......X", "XXXXXXXXX"};
    public static final String[] MODS = {
            "..XXXXX..", ".XXXXXXX.", "XXXXXXXXX", "XX.XXX.XX", "XXXXXXXXX", "XXXXXXXXX", ".XXXXXXX.", "..XXXXX..", "........."};



    /** Draws every 'X' cell of the picture in one colour. */
    public static void draw(GuiGraphicsExtractor g, String[] rows, int x, int y, int scale, int color) {
        for (int r = 0; r < rows.length; r++) {
            String row = rows[r];
            int c = 0;
            while (c < row.length()) {
                if (row.charAt(c) != 'X') { c++; continue; }
                int start = c;
                while (c < row.length() && row.charAt(c) == 'X') c++;
                g.fill(x + start * scale, y + r * scale, x + c * scale, y + (r + 1) * scale, color);
            }
        }
    }

    public static void logo(GuiGraphicsExtractor g, int x, int y, int scale) {
        logo(g, x, y, scale, Ui.ACCENT, Ui.TEXT);
    }

    public static void logo(GuiGraphicsExtractor g, int x, int y, int scale, int armColor, int centerColor) {
        for (int r = 0; r < LOGO.length; r++) {
            for (int c = 0; c < LOGO[r].length(); c++) {
                char ch = LOGO[r].charAt(c);
                if (ch == '.') continue;
                g.fill(x + c * scale, y + r * scale, x + (c + 1) * scale, y + (r + 1) * scale,
                        ch == 'G' ? armColor : centerColor);
            }
        }
    }

    // ------------------------------------------------------------------ module icons (editable PNG files)

    private record IconTexture(net.minecraft.resources.Identifier id, int pixelSize) {}
    private static final java.util.Map<String, IconTexture> ICONS = new java.util.HashMap<>();

    /** Returns a PNG icon rendered at the exact physical pixel size for the current GUI scale and tint. */
    private static IconTexture icon(String assetPath, int pixelSize, int tint) {
        String key = assetPath + "|" + pixelSize + "|" + Integer.toHexString(tint);
        IconTexture cached = ICONS.get(key);
        if (cached != null) return cached;
        try (java.io.InputStream in = Pixel.class.getResourceAsStream("/assets/critclient/textures/" + assetPath)) {
            if (in == null) return null;
            com.mojang.blaze3d.platform.NativeImage source = com.mojang.blaze3d.platform.NativeImage.read(in);
            int actual = Math.min(pixelSize, Math.min(source.getWidth(), source.getHeight()));
            com.mojang.blaze3d.platform.NativeImage out = new com.mojang.blaze3d.platform.NativeImage(actual, actual, true);
            try {
                if (source.getWidth() == actual && source.getHeight() == actual) {
                    out.copyFrom(source);
                } else {
                    scalePixels(source, out);
                }
                tintPixels(out, tint);
                net.minecraft.client.renderer.texture.DynamicTexture texture =
                        new net.minecraft.client.renderer.texture.DynamicTexture(() -> "Crit Client icon " + assetPath, out);
                String safe = assetPath.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9/_-]", "_");
                net.minecraft.resources.Identifier texId = net.minecraft.resources.Identifier.fromNamespaceAndPath(
                        "critclient", "icons/" + safe + "_" + Integer.toHexString(tint) + "_" + actual);
                net.minecraft.client.Minecraft.getInstance().getTextureManager().register(texId, texture);
                cached = new IconTexture(texId, actual);
                ICONS.put(key, cached);
                return cached;
            } finally {
                source.close();
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** Area-averages (premultiplied alpha) the source icon into {@code out}, preserving antialiasing on downscale. */
    private static void scalePixels(com.mojang.blaze3d.platform.NativeImage source,
                                    com.mojang.blaze3d.platform.NativeImage out) {
        int sw = source.getWidth(), sh = source.getHeight(), dw = out.getWidth(), dh = out.getHeight();
        int[][] xIdx = new int[dw][], yIdx = new int[dh][];
        float[][] xWt = new float[dw][], yWt = new float[dh][];
        buildWeights(sw, dw, xIdx, xWt);
        buildWeights(sh, dh, yIdx, yWt);
        for (int dy = 0; dy < dh; dy++) {
            int[] ys = yIdx[dy];
            float[] yws = yWt[dy];
            for (int dx = 0; dx < dw; dx++) {
                int[] xs = xIdx[dx];
                float[] xws = xWt[dx];
                float alpha = 0, red = 0, green = 0, blue = 0;
                for (int iy = 0; iy < ys.length; iy++) {
                    int sy = ys[iy];
                    float wy = yws[iy];
                    for (int ix = 0; ix < xs.length; ix++) {
                        int argb = source.getPixel(xs[ix], sy);
                        float a = ((argb >>> 24) & 0xFF) / 255f;
                        float w = xws[ix] * wy * a;
                        alpha += w;
                        red += w * ((argb >> 16) & 0xFF);
                        green += w * ((argb >> 8) & 0xFF);
                        blue += w * (argb & 0xFF);
                    }
                }
                int a8 = clamp8(Math.round(alpha * 255f));
                if (a8 == 0) {
                    out.setPixel(dx, dy, 0);
                } else {
                    int r8 = clamp8(Math.round(red / alpha));
                    int g8 = clamp8(Math.round(green / alpha));
                    int b8 = clamp8(Math.round(blue / alpha));
                    out.setPixel(dx, dy, (a8 << 24) | (r8 << 16) | (g8 << 8) | b8);
                }
            }
        }
    }

    private static void buildWeights(int src, int dst, int[][] idx, float[][] weights) {
        double step = (double) src / dst;
        for (int d = 0; d < dst; d++) {
            double start = d * step, end = (d + 1) * step;
            int s0 = (int) Math.floor(start);
            int s1 = Math.min(src, (int) Math.ceil(end));
            int n = Math.max(1, s1 - s0);
            int[] ids = new int[n];
            float[] wt = new float[n];
            double sum = 0;
            for (int k = 0; k < n; k++) {
                int s = Math.min(src - 1, s0 + k);
                double overlap = Math.max(0, Math.min(end, s + 1) - Math.max(start, s));
                ids[k] = s;
                wt[k] = (float) overlap;
                sum += overlap;
            }
            if (sum <= 0) {
                ids[0] = Math.min(src - 1, s0);
                wt[0] = 1f;
            } else {
                for (int k = 0; k < n; k++) wt[k] /= (float) sum;
            }
            idx[d] = ids;
            weights[d] = wt;
        }
    }

    private static int clamp8(int v) {
        return v < 0 ? 0 : Math.min(255, v);
    }

    /** Multiplies every pixel by the module tint, matching the old fill-based icon colouring. */
    private static void tintPixels(com.mojang.blaze3d.platform.NativeImage image, int tint) {
        int ta = (tint >>> 24) & 0xFF, tr = (tint >> 16) & 0xFF, tg = (tint >> 8) & 0xFF, tb = tint & 0xFF;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int p = image.getPixel(x, y);
                int a = (p >>> 24) & 0xFF;
                if (a == 0) continue;
                int col = ((a * ta / 255) << 24)
                        | ((((p >> 16) & 0xFF) * tr / 255) << 16)
                        | ((((p >> 8) & 0xFF) * tg / 255) << 8)
                        | ((p & 0xFF) * tb / 255);
                image.setPixel(x, y, col);
            }
        }
    }

    /**
     * Draws a bundled PNG icon as a real GUI texture, downsampled to the exact physical pixels it occupies so it stays
     * sharp at any GUI scale. Tint colours the white artwork.
     */
    public static void drawIconAsset(GuiGraphicsExtractor g, String assetPath, int x, int y, int box, int tint) {
        if (box <= 0) return;
        int guiScale = Math.max(1, net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale());
        int pixelSize = Math.max(1, box * guiScale);
        IconTexture tex = icon(assetPath, pixelSize, tint);
        if (tex == null) return;
        g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, tex.id, x, y, 0, 0,
                box, box, tex.pixelSize, tex.pixelSize, tex.pixelSize, tex.pixelSize);
    }

    /** Draws a module's PNG icon (assets/critclient/textures/modules/&lt;id&gt;.png). */
    public static void drawIcon(GuiGraphicsExtractor g, String id, int x, int y, int scale, int tint) {
        drawIconAsset(g, "modules/" + id + ".png", x, y, iconSize(id) * scale, tint);
    }

    public static int iconSize(String id) {
        return 13;
    }

    private Pixel() {}
}
