package dev.crit.client.modules;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import dev.crit.client.skins.AuthState;
import dev.crit.client.skins.OfflineSkin;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;

public final class CustomTotemModule extends Module {
    public enum Style {
        MINI_ME("Mini Me"), PLUSHIE("Plushie"), MODEL_3D("3D Model");

        public final String label;
        Style(String label) { this.label = label; }
    }

    private static final Pattern USERNAME = Pattern.compile("[a-zA-Z0-9_]{0,16}");
    private Style style = Style.MINI_ME;
    private String username = "";
    private CompletableFuture<Optional<PlayerSkinRenderCache.RenderInfo>> lookup;
    private String status = "";
    private ItemStack preview;

    public CustomTotemModule() {
        super("custom_totem", "Custom Totem", "Put a player skin on your totem.", false);
    }

    public Style style() { return style; }
    public void style(Style style) { this.style = Objects.requireNonNull(style); Modules.save(); }
    public String username() { return username; }
    public String status() { return status; }
    public static boolean validName(String value) { return value != null && USERNAME.matcher(value).matches(); }

    /** An empty name always follows the current account, including after a skin or account change. */
    public void username(String value) {
        if (!validName(value)) throw new IllegalArgumentException("Invalid Minecraft username");
        username = value;
        lookup = null;
        status = "";
        Modules.save();
    }

    public ItemStack preview() {
        if (preview == null) preview = new ItemStack(Items.TOTEM_OF_UNDYING);
        return preview;
    }

    public boolean appliesTo(ItemStack stack) {
        return (enabled() || stack == preview) && stack.is(Items.TOTEM_OF_UNDYING);
    }

    /** Called at item extraction time. Never wait for a profile or a texture on the render thread. */
    public PlayerSkin skin(Minecraft mc) {
        status = "";
        if (username.isEmpty() || username.equalsIgnoreCase(mc.getUser().getName())) return ownSkin(mc);
        var connection = mc.getConnection();
        var player = connection == null ? null : connection.getPlayerInfoIgnoreCase(username);
        if (player != null) return player.getSkin();
        if (lookup == null) {
            var profile = ResolvableProfile.createUnresolved(username);
            lookup = mc.playerSkinRenderCache().lookup(profile)
                    .thenApply(info -> info.filter(i -> !i.gameProfile().id().equals(profile.partialProfile().id())))
                    .exceptionally(error -> Optional.empty());
        }
        var result = lookup.getNow(null);
        if (result != null && result.isPresent()) return result.get().playerSkin();
        status = result == null ? "Loading skin..." : "Skin unavailable. Using yours.";
        return ownSkin(mc);
    }

    private static PlayerSkin ownSkin(Minecraft mc) {
        if (mc.player != null) return mc.player.getSkin();
        // The settings preview is also available on the title screen.
        var user = mc.getUser();
        if (AuthState.isLocalSession(user)) {
            PlayerSkin local = OfflineSkin.localSkin(new GameProfile(user.getProfileId(), user.getName()));
            return local != null ? local : DefaultPlayerSkin.get(user.getProfileId());
        }
        return mc.playerSkinRenderCache().getOrDefault(ResolvableProfile.createUnresolved(user.getProfileId())).playerSkin();
    }

    @Override void read(JsonObject o) {
        super.read(o);
        if (o == null) return;
        if (o.has("style") && o.get("style").isJsonPrimitive()) {
            try { style = Style.valueOf(o.get("style").getAsString()); }
            catch (IllegalArgumentException ignored) { style = Style.MINI_ME; }
        }
        if (o.has("username") && o.get("username").isJsonPrimitive() && o.getAsJsonPrimitive("username").isString()) {
            String value = o.get("username").getAsString().trim();
            username = validName(value) ? value : "";
        }
        lookup = null;
        status = "";
    }

    @Override JsonObject write() {
        JsonObject o = super.write();
        o.addProperty("style", style.name());
        o.addProperty("username", username);
        return o;
    }
}
