package dev.crit.client.mixin;

import dev.crit.client.modules.Modules;
import dev.crit.client.ui.Ui;
import dev.crit.client.ui.ChatCopyTarget;
import dev.crit.client.ui.ChatMessages;
import dev.crit.client.ui.ChatStyle;
import dev.crit.client.ui.ChatButton;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin extends Screen {
    @Shadow protected EditBox input;
    @Unique private EditBox critclient$search;
    @Unique private ChatButton critclient$clear, critclient$find;
    @Unique private int critclient$searchX, critclient$searchWidth;
    @Unique private boolean critclient$searching;
    @Unique private String critclient$query = "";
    @Unique private boolean critclient$filtered;
    @Unique private long critclient$copiedUntil;
    @Unique private ChatCopyTarget critclient$copyTarget;

    protected ChatScreenMixin(Component title) { super(title); }

    @Unique private ChatComponent critclient$chat() { return minecraft.gui.hud.getChat(); }

    @Inject(method = "init", at = @At("TAIL"))
    private void critclient$init(CallbackInfo ci) {
        if (!Modules.CHAT_TWEAKS.enabled()) return;
        int top = height - 35;
        critclient$copyTarget = null;
        critclient$clear = addRenderableWidget(new ChatButton(width - 102, top, 46, 16, "Clear", () -> {
            critclient$chat().clearMessages(false);
            critclient$copyTarget = null;
        }));
        critclient$find = addRenderableWidget(new ChatButton(width - 52, top, 48, 16, "Search", this::critclient$toggleSearch));
        critclient$searchWidth = Math.min(240, Math.max(40, width - 114));
        critclient$searchX = width - 110 - critclient$searchWidth;
        critclient$search = addRenderableWidget(new EditBox(font, critclient$searchX + 4, top + 4, critclient$searchWidth - 8, 9,
                Component.literal("Search chat")));
        critclient$search.setBordered(false);
        critclient$search.setTextColor(0xFFFFFFFF);
        critclient$search.setMaxLength(256);
        critclient$search.setHint(Component.literal("Search messages..."));
        critclient$search.setValue(critclient$query);
        critclient$search.setResponder(value -> { critclient$query = value; critclient$filter(); });
        critclient$search.visible = critclient$searching;
        critclient$find.setMessage(Component.literal(critclient$searching ? "Close" : "Search"));
        if (critclient$searching) {
            input.setCanLoseFocus(true);
            setFocused(critclient$search);
        }
        critclient$filter();
    }

    @Unique private void critclient$toggleSearch() {
        critclient$searching = !critclient$searching;
        critclient$search.visible = critclient$searching;
        critclient$find.setMessage(Component.literal(critclient$searching ? "Close" : "Search"));
        input.setCanLoseFocus(true);
        setFocused(critclient$searching ? critclient$search : input);
        if (!critclient$searching) input.setCanLoseFocus(false);
        critclient$filter();
    }

    @Unique private void critclient$filter() {
        critclient$copyTarget = null;
        String query = critclient$searching ? critclient$query : "";
        critclient$chat().setVisibleMessageFilter(message -> query.isEmpty() || ChatMessages.matches(message, query));
        critclient$chat().resetChatScroll();
        critclient$filtered = !query.isEmpty();
    }

    @Inject(method = "removed", at = @At("HEAD"))
    private void critclient$restore(CallbackInfo ci) {
        if (critclient$filtered) {
            critclient$chat().setVisibleMessageFilter(message -> true);
            critclient$filtered = false;
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void critclient$searchKey(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (!Modules.CHAT_TWEAKS.enabled() || critclient$search == null || !critclient$search.visible || !critclient$search.isFocused()) return;
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) critclient$toggleSearch();
        else if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER || event.key() == GLFW.GLFW_KEY_TAB) setFocused(input);
        else critclient$search.keyPressed(event);
        cir.setReturnValue(true);
    }

    @Redirect(method = "keyPressed", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/Screen;keyPressed(Lnet/minecraft/client/input/KeyEvent;)Z"))
    private boolean critclient$keepHistoryFocus(Screen screen, KeyEvent event) {
        // Command suggestions already had first refusal. Let vanilla recall history without
        // Screen's arrow navigation moving focus to Clear/Search and consuming the next Enter.
        if (Modules.CHAT_TWEAKS.enabled() && getFocused() == input
                && (event.key() == GLFW.GLFW_KEY_UP || event.key() == GLFW.GLFW_KEY_DOWN)) return false;
        return super.keyPressed(event);
    }

    @Unique private ChatCopyTarget critclient$hover(double mx, double my) {
        var chat = critclient$chat();
        var access = (ChatComponentAccessor) chat;
        double scale = access.critclient$scale();
        if (scale <= 0) return null;
        return ChatMessages.hover(access.critclient$lines(), access.critclient$scroll(), chat.getLinesPerPage(),
                scale, access.critclient$lineHeight(), access.critclient$width(), width, height, mx, my);
    }

    @Inject(method = "mouseScrolled", at = @At("HEAD"))
    private void critclient$scroll(double mx, double my, double dx, double dy, CallbackInfoReturnable<Boolean> cir) {
        critclient$copyTarget = null;
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void critclient$prepare(GuiGraphicsExtractor g, int mx, int my, float delta, CallbackInfo ci) {
        if (critclient$clear == null) return;
        boolean enabled = Modules.CHAT_TWEAKS.enabled();
        critclient$clear.visible = enabled;
        critclient$find.visible = enabled;
        critclient$search.visible = enabled && critclient$searching;
        if (!enabled) {
            if (critclient$filtered) {
                critclient$chat().setVisibleMessageFilter(message -> true);
                critclient$filtered = false;
            }
            return;
        }
        if (critclient$search.visible) ChatStyle.panel(g, critclient$searchX, height - 35, critclient$searchWidth, 16, ChatStyle.background());
    }

    @Redirect(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V"))
    private void critclient$inputBackground(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
        if (ChatStyle.rounded()) ChatStyle.panel(g, x1, y1, x2 - x1, y2 - y1, color);
        else g.fill(x1, y1, x2, y2, color);
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void critclient$render(GuiGraphicsExtractor g, int mx, int my, float delta, CallbackInfo ci) {
        if (!Modules.CHAT_TWEAKS.enabled() || critclient$clear == null) return;
        ChatCopyTarget hover = critclient$hover(mx, my);
        critclient$copyTarget = hover;
        if (hover == null) return;
        g.pose().pushMatrix().translate(hover.x(), hover.y()).scale(hover.scale(), hover.scale());
        ChatStyle.copyAction(g, font, System.currentTimeMillis() < critclient$copiedUntil ? "Done" : "Copy",
                Math.round(hover.height() / hover.scale()), hover.contains(mx, my));
        g.pose().popMatrix();
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void critclient$click(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (!Modules.CHAT_TWEAKS.enabled() || event.button() != 0 || critclient$clear == null) return;
        // Handle toolbar widgets before chat links and command suggestions.
        if (event.y() >= height - 35 && event.y() < height - 19) {
            if (critclient$clear.mouseClicked(event, doubleClick)) { setFocused(input); cir.setReturnValue(true); return; }
            if (critclient$find.mouseClicked(event, doubleClick)) { cir.setReturnValue(true); return; }
            if (critclient$search.visible && Ui.in(event.x(), event.y(), critclient$searchX, height - 35, critclient$searchWidth, 16)) {
                input.setCanLoseFocus(true);
                setFocused(critclient$search);
                critclient$search.mouseClicked(event, doubleClick);
                cir.setReturnValue(true); return;
            }
        }
        ChatCopyTarget hover = critclient$hover(event.x(), event.y());
        if (hover != null && hover.contains(event.x(), event.y())) {
            minecraft.keyboardHandler.setClipboard(ChatMessages.copyText(hover.message()));
            critclient$copiedUntil = System.currentTimeMillis() + 1000;
            cir.setReturnValue(true);
        }
    }
}
