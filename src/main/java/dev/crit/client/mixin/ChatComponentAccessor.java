package dev.crit.client.mixin;

import java.util.List;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ChatComponent.class)
public interface ChatComponentAccessor {
    @Accessor("trimmedMessages") List<GuiMessage.Line> critclient$lines();
    @Accessor("chatScrollbarPos") int critclient$scroll();
    @Invoker("getScale") double critclient$scale();
    @Invoker("getWidth") int critclient$width();
    @Invoker("getLineHeight") int critclient$lineHeight();
}
