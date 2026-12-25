package dev.crit.client.modules;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.EntityHitboxDebugRenderer;

public final class HitboxModule extends Module {
    private boolean highlightTarget = true;
    private EntityHitboxDebugRenderer playerRenderer;

    public HitboxModule() {
        super("hitbox", "Hitbox", "Show player hitboxes and highlight the player you look at.", false);
    }

    public boolean highlightTarget() { return highlightTarget; }
    public void highlightTarget(boolean on) { highlightTarget = on; Modules.save(); }

    public void emitGizmos(Frustum frustum, double cameraX, double cameraY, double cameraZ, float partialTick) {
        if (!enabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.getConnection() == null) return;
        // F3+B already runs the native renderer, so an extra pass would duplicate player hitboxes.
        if (mc.debugEntries.isCurrentlyEnabled(DebugScreenEntries.ENTITY_HITBOXES)) return;
        if (playerRenderer == null) playerRenderer = new EntityHitboxDebugRenderer(mc);
        playerRenderer.emitGizmos(cameraX, cameraY, cameraZ,
                mc.getConnection().createDebugValueAccess(), frustum, partialTick);
    }

    @Override
    void read(JsonObject o) {
        super.read(o);
        if (o != null && o.has("highlightTarget")) highlightTarget = o.get("highlightTarget").getAsBoolean();
    }

    @Override
    JsonObject write() {
        JsonObject o = super.write();
        o.addProperty("highlightTarget", highlightTarget);
        return o;
    }
}
