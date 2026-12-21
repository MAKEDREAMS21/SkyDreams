package com.skydreams.mixin;

import com.skydreams.social.InGameChatManager;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Routes plain chat messages typed inside an active SkyDreams Chat Tab (Guild, Party, or open DM tab)
 * to the corresponding vanilla Hypixel command (/gc, /pc, /msg). Slash commands always pass through untouched.
 */
@Mixin(ChatScreen.class)
public class ChatScreenMixin {
    @ModifyVariable(
        method = "handleChatInput(Ljava/lang/String;Z)V",
        at = @At("HEAD"),
        argsOnly = true,
        index = 1
    )
    private String skydreams$routeTabChatInput(String message) {
        return InGameChatManager.INSTANCE.routeOutgoingInput(message);
    }
}
