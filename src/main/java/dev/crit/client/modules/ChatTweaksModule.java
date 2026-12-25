package dev.crit.client.modules;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;

public final class ChatTweaksModule extends Module {
    private boolean rounded;

    public ChatTweaksModule() {
        super("chat_tweaks", "Chat Tweaks", "Copy hovered messages, clear the chat, and search your chat history.", false);
    }

    public boolean rounded() { return rounded; }
    public void rounded(boolean value) { rounded = value; Modules.save(); }

    @Override public void onEnable() { rewrap(); }
    @Override public void onDisable() { rewrap(); }

    private void rewrap() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui != null && mc.gui.hud != null) mc.gui.hud.getChat().rescaleChat();
    }

    @Override void read(JsonObject o) {
        super.read(o);
        if (o != null && o.has("rounded")) rounded = o.get("rounded").getAsBoolean();
    }

    @Override JsonObject write() {
        JsonObject o = super.write();
        o.addProperty("rounded", rounded);
        return o;
    }
}
