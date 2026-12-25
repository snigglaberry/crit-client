package dev.crit.client.modules;

import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.Identifier;

/** Captures the death position once, before respawn or movement can change it. */
public final class DeathCordsModule extends Module {
    private boolean chatMessage = true;

    public DeathCordsModule() {
        super("death_cords", "Death Cords", "See and copy your coordinates on the death screen, with an optional chat message.", false);
    }

    public boolean chatMessage() { return chatMessage; }
    public void chatMessage(boolean value) { chatMessage = value; Modules.save(); }

    /** Called once by the death screen constructor, or by the death packet for instant respawns. */
    public DeathLocation recordDeath(LocalPlayer player) {
        if (!enabled()) return null;
        var pos = player.blockPosition();
        DeathLocation death = new DeathLocation(pos.getX(), pos.getY(), pos.getZ(), player.level().dimension().identifier());
        if (chatMessage) Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(death.chatMessage());
        return death;
    }

    public record DeathLocation(int x, int y, int z, Identifier dimension) {
        public String coordinates() { return "X: " + x + "  Y: " + y + "  Z: " + z; }
        public String clipboardText() { return x + " " + y + " " + z; }

        public String dimensionName() {
            return switch (dimension.toString()) {
                case "minecraft:overworld" -> "Overworld";
                case "minecraft:the_nether" -> "The Nether";
                case "minecraft:the_end" -> "The End";
                default -> dimension.toString();
            };
        }

        public Component chatMessage() {
            return Component.literal("[Death Cords] ").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal(coordinates()).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(" (" + dimensionName() + ")").withStyle(ChatFormatting.GRAY))
                    .withStyle(style -> style.withClickEvent(new ClickEvent.CopyToClipboard(clipboardText()))
                            .withHoverEvent(new HoverEvent.ShowText(Component.literal("Click to copy death coordinates"))));
        }
    }

    @Override
    void read(JsonObject o) {
        super.read(o);
        if (o != null && o.has("chatMessage")) chatMessage = o.get("chatMessage").getAsBoolean();
    }

    @Override
    JsonObject write() {
        JsonObject o = super.write();
        o.addProperty("chatMessage", chatMessage);
        return o;
    }
}
