package dev.crit.client.mixin;

import dev.crit.client.CritScreen;
import dev.crit.client.title.PauseDoll;
import dev.crit.client.ui.ButtonTheme;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PauseScreen.class)
public abstract class PauseScreenMixin extends Screen {
    @Unique private static final Identifier CRITCLIENT_LOGO = Identifier.fromNamespaceAndPath("critclient", "textures/gui/title_logo.png");
    @Unique private static final int CRITCLIENT_LOGO_W = 768, CRITCLIENT_LOGO_H = 395;
    @Unique private int critclient$logoY;
    @Unique private int critclient$logoWidth;
    @Unique private int critclient$logoHeight;
    @Unique private int critclient$menuTop;
    @Unique private int critclient$menuRight;
    @Unique private int critclient$menuBottom;
    @Unique private List<PauseDoll.Rect> critclient$buttonRects = List.of();

    protected PauseScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("RETURN"))
    private void critclient$setupMenu(CallbackInfo ci) {
        if (!((PauseScreen) (Object) this).showsPauseMenu()) {
            PauseDoll.setButtonRects(List.of());
            return;
        }
        PauseDoll.reset();

        // Keep vanilla's buttons, including server-provided dialogs and their confirmation callbacks.
        Map<Integer, List<AbstractWidget>> rows = new TreeMap<>();
        int left = Integer.MAX_VALUE, right = Integer.MIN_VALUE;
        for (GuiEventListener child : new ArrayList<>(children())) {
            if (child instanceof StringWidget label && label.getMessage().equals(this.title)) {
                removeWidget(label);
                continue;
            }
            if (!(child instanceof AbstractButton button)) continue;
            rows.computeIfAbsent(button.getY(), y -> new ArrayList<>()).add(button);
            left = Math.min(left, button.getX());
            right = Math.max(right, button.getRight());
            if (button instanceof SpriteIconButton || button.getWidth() <= 24) ButtonTheme.styleIcon(button);
            else ButtonTheme.style(button);
        }
        if (rows.isEmpty()) {
            this.critclient$buttonRects = List.of();
            PauseDoll.setButtonRects(List.of());
            return;
        }

        SpriteIconButton crit = SpriteIconButton.builder(Component.literal("Crit Client"),
                        b -> Minecraft.getInstance().setScreenAndShow(new CritScreen(this)), true)
                .width(20)
                .sprite(Identifier.fromNamespaceAndPath("critclient", "pause_menu/crit"), 14, 14)
                .withTootip().build();
        ButtonTheme.styleIcon(crit);
        List<AbstractWidget> miniButtons = rows.values().stream()
                .filter(widgets -> widgets.stream().allMatch(widget -> widget.getWidth() <= 24))
                .findFirst().orElse(null);
        if (miniButtons == null) {
            miniButtons = new ArrayList<>();
            rows.put(rows.keySet().iterator().next() - 1, miniButtons);
        }
        miniButtons.add(crit);
        addRenderableWidget(crit);

        int count = rows.size();
        int gap = this.height < 200 ? 2 : 4;
        int logoRoom = Math.max(0, this.height - 24 - count * 20 - gap * (count - 1));
        int logoHeight = Math.min(102, logoRoom);
        this.critclient$logoWidth = Math.max(0, Math.min(Math.min(196, this.width - 24), logoHeight * CRITCLIENT_LOGO_W / CRITCLIENT_LOGO_H));
        this.critclient$logoHeight = this.critclient$logoWidth * CRITCLIENT_LOGO_H / CRITCLIENT_LOGO_W;
        int logoGap = this.critclient$logoHeight > 0 ? 10 : 0;
        int buttonHeight = Math.min(20, Math.max(15,
                (this.height - 12 - this.critclient$logoHeight - logoGap - gap * (count - 1)) / count));
        int totalHeight = count * buttonHeight + (count - 1) * gap;
        this.critclient$logoY = Math.max(6, (this.height - totalHeight - this.critclient$logoHeight - logoGap) / 2 - 20);
        int top = this.critclient$logoY + this.critclient$logoHeight + logoGap;
        int menuWidth = Math.min(204, Math.max(1, this.width - 24));
        int menuX = (this.width - menuWidth) / 2;
        int originalWidth = Math.max(1, right - left);
        int row = 0;
        for (List<AbstractWidget> widgets : rows.values()) {
            if (widgets == miniButtons) {
                int rowWidth = widgets.size() * buttonHeight + (widgets.size() - 1) * 4;
                int miniX = (this.width - rowWidth) / 2;
                for (AbstractWidget widget : widgets) {
                    widget.setRectangle(buttonHeight, buttonHeight, miniX, top + row * (buttonHeight + gap));
                    widget.setTabOrderGroup(row);
                    miniX += buttonHeight + 4;
                }
                row++;
                continue;
            }
            for (AbstractWidget widget : widgets) {
                int x = menuX + (widget.getX() - left) * menuWidth / originalWidth;
                int end = menuX + (widget.getRight() - left) * menuWidth / originalWidth;
                widget.setPosition(x, top + row * (buttonHeight + gap));
                widget.setSize(Math.max(1, end - x), buttonHeight);
                widget.setTabOrderGroup(row);
            }
            row++;
        }
        this.critclient$menuTop = top;
        this.critclient$menuRight = menuX + menuWidth;
        this.critclient$menuBottom = top + totalHeight;
        this.critclient$buttonRects = new ArrayList<>();
        for (GuiEventListener child : children()) {
            if (child instanceof AbstractButton button) {
                this.critclient$buttonRects.add(new PauseDoll.Rect(button.getX(), button.getY(),
                        button.getWidth(), button.getHeight()));
            }
        }
        PauseDoll.setButtonRects(this.critclient$buttonRects);
    }

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void critclient$drawExtras(GuiGraphicsExtractor g, int mx, int my, float pt, CallbackInfo ci) {
        if (!critclient$showsPauseMenu()) return;
        if (this.critclient$logoWidth > 0 && this.critclient$logoHeight > 0) {
            g.blit(RenderPipelines.GUI_TEXTURED, CRITCLIENT_LOGO, (this.width - this.critclient$logoWidth) / 2,
                    this.critclient$logoY, 0, 0, this.critclient$logoWidth, this.critclient$logoHeight,
                    CRITCLIENT_LOGO_W, CRITCLIENT_LOGO_H, CRITCLIENT_LOGO_W, CRITCLIENT_LOGO_H);
        }
        PauseDoll.draw(g, Minecraft.getInstance(), this.critclient$menuTop, this.critclient$menuRight,
                this.critclient$menuBottom, this.width, this.height, mx);
    }

    @Unique
    private boolean critclient$showsPauseMenu() {
        return ((PauseScreen) (Object) this).showsPauseMenu();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (critclient$showsPauseMenu()
                && PauseDoll.mouseClicked(event.x(), event.y(), event.button(), this.critclient$menuTop,
                this.critclient$menuRight, this.critclient$menuBottom, this.width, this.height)) {
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (critclient$showsPauseMenu()
                && PauseDoll.mouseDragged(event.x(), event.y(), this.critclient$menuTop,
                this.critclient$menuRight, this.critclient$menuBottom, this.width, this.height)) {
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (critclient$showsPauseMenu() && PauseDoll.mouseReleased(event.button())) return true;
        return super.mouseReleased(event);
    }
}
