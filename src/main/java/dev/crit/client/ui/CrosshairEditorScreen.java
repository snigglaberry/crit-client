package dev.crit.client.ui;

import dev.crit.client.FilePicker;
import dev.crit.client.Net;
import dev.crit.client.modules.CrosshairModule;
import dev.crit.client.modules.Modules;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * A 16x16 pixel editor for drawing a custom crosshair. Left-click paints, right-click erases,
 * dragging paints a continuous stroke, and the optional mirrors keep the design symmetrical.
 */
public final class CrosshairEditorScreen extends Screen {
    private static final int SIZE = CrosshairModule.CUSTOM_SIZE;

    private record Box(int x, int y, int w, int h) {
        boolean hit(double mx, double my) { return Ui.in(mx, my, x, y, w, h); }
    }

    private final Screen parent;
    private final boolean target;
    private final IntConsumer onSaved;
    private final int[] pixels = new int[SIZE * SIZE];
    private final Deque<int[]> undo = new ArrayDeque<>();

    private int cell = 8, canvasSize, canvasX, canvasY;
    private int panelX, panelY, panelW, panelH, pad, sideW, sideX;
    private int previewBox, previewX, previewY, contentH, gap, footerH;
    private int mirrorXBoxY, mirrorYBoxY, sideRowH;
    private Box undoBtn, clearBtn, cancelBtn, saveBtn, importBtn, mirrorXRow, mirrorYRow;

    private boolean mirrorX, mirrorY;
    private int drawing = -1; // 1 = paint, 0 = erase, -1 = idle
    private int lastCx = -1, lastCy = -1;
    private volatile boolean importing;
    private String status = "";
    private boolean statusErr;

    public CrosshairEditorScreen(Screen parent, boolean target, IntConsumer onSaved) {
        super(Component.literal("Custom Crosshair"));
        this.parent = parent;
        this.target = target;
        this.onSaved = onSaved;
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void init() {
        pad = Math.clamp(width / 60, 8, 14);
        int headerH = 27;
        gap = 8;
        footerH = 20;
        sideW = width < 390 ? 128 : 156;
        int panelBudgetH = Math.min(height - 8, 330);
        int contentBudgetH = Math.max(60, panelBudgetH - pad * 2 - headerH - gap - footerH);
        int canvasBudgetW = Math.max(SIZE * 4, width - 12 - pad * 2 - 14 - sideW);
        int fitCell = Math.min(18, Math.min(contentBudgetH / SIZE, canvasBudgetW / SIZE));
        cell = Math.max(3, fitCell);
        canvasSize = cell * SIZE;
        contentH = Math.max(canvasSize, 110);
        if (contentH > contentBudgetH) contentH = Math.max(canvasSize, contentBudgetH);
        panelW = pad * 2 + canvasSize + 14 + sideW;
        panelH = pad * 2 + headerH + contentH + gap + footerH;
        panelX = (width - panelW) / 2;
        panelY = Math.max(4, (height - panelH) / 2);
        canvasX = panelX + pad;
        canvasY = panelY + pad + headerH;
        sideX = canvasX + canvasSize + 14;

        boolean compact = contentH < 132;
        sideRowH = compact ? 16 : 19;
        int importH = compact ? 16 : 18;
        int gap1 = compact ? 4 : 6;
        int gap2 = compact ? 4 : 6;
        int fixedSide = 11 + gap1 + sideRowH * 2 + 2 + gap2 + importH;
        previewBox = Math.clamp(contentH - fixedSide, 24, 52);
        previewX = sideX;
        previewY = canvasY + 11;
        mirrorXBoxY = previewY + previewBox + gap1;
        mirrorYBoxY = mirrorXBoxY + sideRowH + 2;
        int importY = mirrorYBoxY + sideRowH + gap2;
        mirrorXRow = new Box(sideX, mirrorXBoxY, sideW, sideRowH);
        mirrorYRow = new Box(sideX, mirrorYBoxY, sideW, sideRowH);
        importBtn = new Box(sideX, importY, sideW, importH);

        int footerY = canvasY + contentH + gap;
        int btnY = footerY + (footerH - 18) / 2;
        undoBtn = new Box(canvasX, btnY, 46, 18);
        clearBtn = new Box(canvasX + 50, btnY, 46, 18);
        int saveW = 46;
        saveBtn = new Box(panelX + panelW - pad - saveW, btnY, saveW, 18);
        int cancelW = 54;
        cancelBtn = new Box(saveBtn.x() - 6 - cancelW, btnY, cancelW, 18);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float pt) {
        super.extractRenderState(g, mx, my, pt);
        Font font = Ui.font(this.font);
        g.fill(0, 0, width, height, Ui.BACKDROP);
        Ui.panel(g, panelX, panelY, panelW, panelH, Ui.TILE, Ui.PANEL, Ui.EDGE_LIGHT);

        g.text(font, Ui.heading("Custom crosshair"), panelX + pad, panelY + pad - 2, Ui.TEXT, false);
        String hint = status.isEmpty() ? "Left-click to draw, right-click to erase" : status;
        int hintColor = status.isEmpty() ? Ui.DIM : statusErr ? Ui.ERR : Ui.MUTED;
        Ui.text(g, font, Ui.trim(font, hint, panelW - pad * 2), panelX + pad, panelY + pad + 11, hintColor);

        drawCanvas(g, font, mx, my);
        drawSide(g, font, mx, my);

        drawButton(g, font, undoBtn, "Undo", false, !undo.isEmpty(), mx, my);
        drawButton(g, font, clearBtn, "Clear", false, hasPixels(), mx, my);
        drawButton(g, font, cancelBtn, "Cancel", false, true, mx, my);
        drawButton(g, font, saveBtn, "Save", true, true, mx, my);
    }

    private void drawCanvas(GuiGraphicsExtractor g, Font font, int mx, int my) {
        Ui.box(g, canvasX - 2, canvasY - 2, canvasSize + 4, canvasSize + 4, Ui.FIELD, Ui.EDGE_LIGHT);
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                if ((pixels[y * SIZE + x] >>> 24) == 0) continue;
                int x0 = canvasX + x * cell, y0 = canvasY + y * cell;
                g.fill(x0, y0, x0 + cell, y0 + cell, 0xFFFFFFFF);
            }
        }
        int grid = Ui.mix(Ui.FIELD, Ui.EDGE_LIGHT, 0.24f);
        for (int i = 1; i < SIZE; i++) {
            Ui.rect(g, canvasX + i * cell, canvasY, 1, canvasSize, grid);
            Ui.rect(g, canvasX, canvasY + i * cell, canvasSize, 1, grid);
        }
        int idx = cellAt(mx, my);
        if (idx >= 0) {
            int hx = canvasX + (idx % SIZE) * cell, hy = canvasY + (idx / SIZE) * cell;
            g.outline(hx, hy, cell, cell, Ui.ACCENT);
        }
    }

    private void drawSide(GuiGraphicsExtractor g, Font font, int mx, int my) {
        Ui.text(g, font, "Preview", sideX, canvasY, Ui.MUTED);
        Ui.box(g, previewX, previewY, previewBox, previewBox, Ui.FIELD, Ui.EDGE);
        CrosshairModule c = Modules.CROSSHAIR;
        boolean inv = c.invert();
        int tint = inv ? 0xFFFFFFFF : c.colorFor(target);
        int scale = Math.max(1, previewBox / SIZE);
        int tw = SIZE * scale;
        CrosshairModule.drawPixels(g, SIZE, SIZE, pixels, tint, inv,
                previewX + (previewBox - tw) / 2, previewY + (previewBox - tw) / 2, scale);

        drawSideToggle(g, font, mirrorXRow, "Mirror horizontally", mirrorX, mx, my);
        drawSideToggle(g, font, mirrorYRow, "Mirror vertically", mirrorY, mx, my);
        drawButton(g, font, importBtn, importing ? "Importing..." : "Import image...", false, !importing, mx, my);
    }

    private void drawSideToggle(GuiGraphicsExtractor g, Font font, Box b, String label, boolean on, int mx, int my) {
        boolean hov = b.hit(mx, my);
        String caption = Ui.trim(font, label, b.w() - 34);
        Ui.text(g, font, caption, b.x(), b.y() + (b.h() - 8) / 2, hov ? Ui.TEXT : on ? Ui.TEXT : Ui.MUTED);
        Ui.switchControl(g, b.x() + b.w() - 26, b.y() + (b.h() - 12) / 2, on, hov);
    }

    private void drawButton(GuiGraphicsExtractor g, Font font, Box b, String label, boolean primary,
                            boolean enabled, int mx, int my) {
        boolean hov = enabled && b.hit(mx, my);
        int fill, edge, text;
        if (!enabled) {
            fill = Ui.TILE; edge = Ui.EDGE; text = Ui.DIM;
        } else if (primary) {
            fill = hov ? Ui.ACCENT_HOVER : Ui.ACCENT;
            edge = fill;
            text = Theme.onColor(fill);
        } else {
            fill = hov ? Ui.TILE_HOVER : Ui.TILE;
            edge = hov ? Ui.ACCENT_DARK : Ui.EDGE_LIGHT;
            text = Ui.TEXT;
        }
        Ui.box(g, b.x(), b.y(), b.w(), b.h(), fill, edge);
        String caption = Ui.trim(font, label, b.w() - 6);
        g.text(font, caption, b.x() + (b.w() - font.width(caption)) / 2, b.y() + (b.h() - 8) / 2, text, false);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean dbl) {
        double mx = event.x(), my = event.y();
        if (event.button() == 0 && clickUi(mx, my)) return true;
        if ((event.button() == 0 || event.button() == 1) && cellAt(mx, my) >= 0) {
            pushUndo();
            drawing = event.button() == 0 ? 1 : 0;
            lastCx = -1;
            lastCy = -1;
            paintAt(mx, my);
            return true;
        }
        return super.mouseClicked(event, dbl);
    }

    private boolean clickUi(double mx, double my) {
        if (undoBtn.hit(mx, my)) {
            if (!undo.isEmpty()) {
                System.arraycopy(undo.pop(), 0, pixels, 0, pixels.length);
                status = "";
                statusErr = false;
            }
            return true;
        }
        if (clearBtn.hit(mx, my)) {
            if (hasPixels()) {
                pushUndo();
                Arrays.fill(pixels, 0);
                status = "Canvas cleared.";
                statusErr = false;
            }
            return true;
        }
        if (cancelBtn.hit(mx, my)) {
            close();
            return true;
        }
        if (saveBtn.hit(mx, my)) {
            save();
            return true;
        }
        if (importBtn.hit(mx, my)) {
            if (!importing) importImage();
            return true;
        }
        if (mirrorXRow.hit(mx, my)) {
            mirrorX = !mirrorX;
            return true;
        }
        if (mirrorYRow.hit(mx, my)) {
            mirrorY = !mirrorY;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (drawing >= 0) {
            paintAt(event.x(), event.y());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (drawing >= 0) {
            drawing = -1;
            lastCx = -1;
            lastCy = -1;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) {
            close();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        close();
    }

    private void close() {
        minecraft.setScreenAndShow(parent);
    }

    // ------------------------------------------------------------------ canvas logic

    private int cellAt(double mx, double my) {
        if (!Ui.in(mx, my, canvasX, canvasY, canvasSize, canvasSize)) return -1;
        int cx = (int) ((mx - canvasX) / cell);
        int cy = (int) ((my - canvasY) / cell);
        if (cx < 0 || cy < 0 || cx >= SIZE || cy >= SIZE) return -1;
        return cy * SIZE + cx;
    }

    private void paintAt(double mx, double my) {
        if (drawing < 0) return;
        int idx = cellAt(mx, my);
        if (idx < 0) {
            lastCx = -1;
            lastCy = -1;
            return;
        }
        int cx = idx % SIZE, cy = idx / SIZE;
        boolean on = drawing == 1;
        if (lastCx >= 0) paintLine(lastCx, lastCy, cx, cy, on);
        else setCell(cx, cy, on);
        lastCx = cx;
        lastCy = cy;
    }

    private void paintLine(int x0, int y0, int x1, int y1, boolean on) {
        int dx = Math.abs(x1 - x0), sx = x0 < x1 ? 1 : -1;
        int dy = -Math.abs(y1 - y0), sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;
        while (true) {
            setCell(x0, y0, on);
            if (x0 == x1 && y0 == y1) break;
            int e2 = 2 * err;
            if (e2 >= dy) { err += dy; x0 += sx; }
            if (e2 <= dx) { err += dx; y0 += sy; }
        }
    }

    private void setCell(int x, int y, boolean on) {
        int value = on ? 0xFFFFFFFF : 0;
        pixels[y * SIZE + x] = value;
        if (mirrorX) pixels[y * SIZE + (SIZE - 1 - x)] = value;
        if (mirrorY) pixels[(SIZE - 1 - y) * SIZE + x] = value;
        if (mirrorX && mirrorY) pixels[(SIZE - 1 - y) * SIZE + (SIZE - 1 - x)] = value;
    }

    private boolean hasPixels() {
        for (int p : pixels) if ((p >>> 24) != 0) return true;
        return false;
    }

    private void pushUndo() {
        undo.push(pixels.clone());
        if (undo.size() > 32) undo.removeLast();
    }

    private void save() {
        if (!hasPixels()) {
            status = "Draw at least one pixel first.";
            statusErr = true;
            return;
        }
        int idx = CrosshairModule.addDrawn(pixels);
        if (idx < 0) {
            status = "Couldn't save the crosshair.";
            statusErr = true;
            return;
        }
        if (onSaved != null) onSaved.accept(idx);
        close();
    }

    private void importImage() {
        importing = true;
        status = "Choose a 16x16 image in the window that opened...";
        statusErr = false;
        Net.POOL.execute(() -> {
            Path picked = FilePicker.pickImage("Choose a 16x16 crosshair image");
            Minecraft.getInstance().execute(() -> {
                importing = false;
                if (picked == null) {
                    status = "";
                    return;
                }
                int[] loaded = CrosshairModule.readCustomPixels(picked);
                if (loaded == null) {
                    if (!CrosshairModule.lastRejectedSize.isEmpty()) {
                        status = "Images must be exactly 16x16 pixels (that one is "
                                + CrosshairModule.lastRejectedSize + ").";
                    } else {
                        status = "That file isn't an image Crit Client can read.";
                    }
                    statusErr = true;
                    return;
                }
                pushUndo();
                System.arraycopy(loaded, 0, pixels, 0, pixels.length);
                status = "Loaded the image. Edit it or press Save.";
                statusErr = false;
            });
        });
    }
}
