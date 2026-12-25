package dev.crit.client.ui;

import java.util.List;
import java.util.Locale;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/** Chat hit testing follows vanilla's scaled bottom margin and newest-line-first order. */
public final class ChatMessages {
    public static final int COPY_WIDTH = 22;
    public static final int COPY_SPACE = 26;
    public static final float COPY_TEXT_SCALE = 0.75f;

    /** Keep the message argument, without its sender/team/whisper decoration. */
    public static String copyText(GuiMessage message) {
        String body = translatedBody(message.content());
        if (body != null) return body;
        String text = message.content().getString();
        // Some servers send vanilla-style chat as a literal instead of a translated component.
        if (text.startsWith("<")) {
            int end = text.indexOf("> ");
            if (end > 1 && text.substring(1, end).matches("[A-Za-z0-9_]{1,16}")) return text.substring(end + 2);
        }
        return text;
    }

    private static String translatedBody(Component component) {
        if (component.getContents() instanceof TranslatableContents translated) {
            int index = switch (translated.getKey()) {
                case "chat.type.text", "chat.type.announcement", "chat.type.emote",
                     "commands.message.display.incoming", "commands.message.display.outgoing" -> 1;
                case "chat.type.team.text", "chat.type.team.sent" -> 2;
                default -> -1;
            };
            Object[] args = translated.getArgs();
            if (index >= 0 && index < args.length) {
                Object arg = args[index];
                return arg instanceof Component body ? body.getString() : String.valueOf(arg);
            }
        }
        // Chat-head and formatting mods can wrap the translated message in sibling components.
        for (Component sibling : component.getSiblings()) {
            String body = translatedBody(sibling);
            if (body != null) return body;
        }
        return null;
    }

    public static boolean matches(GuiMessage message, String query) {
        return message.content().getString().toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));
    }

    public static ChatCopyTarget hover(List<GuiMessage.Line> lines, int scroll, int linesPerPage,
                                       double scale, int lineHeight, int chatWidth, int width, int height, double mx, double my) {
        if (scale <= 0 || lineHeight <= 0) return null;
        int bottom = (int) Math.floor((height - 40) / scale);
        int row = (int) Math.floor((bottom - my / scale) / lineHeight);
        int index = row + scroll;
        double right = Math.min(width - 2, (Math.ceil(chatWidth / scale) + 12) * scale);
        float buttonWidth = (float) (COPY_WIDTH * scale);
        float buttonX = (float) (right - (COPY_WIDTH + 4) * scale);
        if (row < 0 || row >= linesPerPage || index < 0 || index >= lines.size()
                || mx < 0 || mx >= right) return null;
        float top = (float) ((bottom - (row + 1) * lineHeight) * scale);
        return new ChatCopyTarget(lines.get(index).parent(), buttonX, top, buttonWidth, (float) (lineHeight * scale), (float) scale);
    }

    private ChatMessages() {}
}
