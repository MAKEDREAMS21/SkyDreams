package com.skydreams.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

@Mixin(ChatComponent.class)
public interface ChatComponentAccessor {
    @Accessor("allMessages")
    List<GuiMessage> skydreams$getAllMessages();

    @Accessor("trimmedMessages")
    List<GuiMessage.Line> skydreams$getTrimmedMessages();

    @Accessor("chatScrollbarPos")
    int skydreams$getChatScrollbarPos();

    @Accessor("chatScrollbarPos")
    void skydreams$setChatScrollbarPos(int pos);

    @Invoker("refreshTrimmedMessages")
    void skydreams$refreshTrimmedMessages();
}
