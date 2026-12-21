package com.skydreams.mixin;

import com.skydreams.social.InGameChatManager;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Purely visual chat decoration, non-destructive tab filtering, deeper 500-line history,
 * and temporary Discord-style gold highlight flash for Jump-to-Mention.
 *
 * Runs AFTER all Fabric ClientReceiveMessageEvents have fired so SBO, Feesh, SkyHanni,
 * RFU, and other SkyBlock mods ALWAYS see 100% original raw Hypixel messages!
 */
@Mixin(ChatComponent.class)
public class ChatComponentMixin {
    @ModifyVariable(
        method = "addServerSystemMessage(Lnet/minecraft/network/chat/Component;)V",
        at = @At("HEAD"),
        argsOnly = true,
        index = 1
    )
    private Component skydreams$decorateServerMessage(Component content) {
        if (content == null) return null;
        return InGameChatManager.INSTANCE.decorateForDisplay(content);
    }

    @ModifyVariable(
        method = "addPlayerMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
        at = @At("HEAD"),
        argsOnly = true,
        index = 1
    )
    private Component skydreams$decoratePlayerMessage(Component content) {
        if (content == null) return null;
        return InGameChatManager.INSTANCE.decorateForDisplay(content);
    }

    /**
     * Non-destructive tab filter: skips ONLY the visible display queue (trimmedMessages)
     * while ALWAYS letting addMessageToQueue save 100% of every message into allMessages!
     */
    @Inject(
        method = "addMessageToDisplayQueue(Lnet/minecraft/client/multiplayer/chat/GuiMessage;)V",
        at = @At("HEAD"),
        cancellable = true
    )
    private void skydreams$filterDisplayQueueOnly(GuiMessage message, CallbackInfo ci) {
        if (message != null && !InGameChatManager.INSTANCE.matchesActiveTab(message.content())) {
            ci.cancel();
        }
    }

    /**
     * Expand chat history from 100 -> 500 messages so Party, Guild, All, and DM tabs
     * keep rich context even during busy SkyBlock hub/loot spam!
     */
    @ModifyConstant(
        method = "addMessageToQueue(Lnet/minecraft/client/multiplayer/chat/GuiMessage;)V",
        constant = @Constant(intValue = 100)
    )
    private int skydreams$expandAllHistoryLimit(int original) {
        return 500;
    }

    @ModifyConstant(
        method = "addMessageToDisplayQueue(Lnet/minecraft/client/multiplayer/chat/GuiMessage;)V",
        constant = @Constant(intValue = 100)
    )
    private int skydreams$expandDisplayHistoryLimit(int original) {
        return 500;
    }

    /**
     * Draws a smooth fading Discord-style warm gold glow behind a jumped-to @mention message!
     */
    @Inject(
        method = "lambda$extractRenderState$1(IILnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IFLnet/minecraft/client/multiplayer/chat/GuiMessage$Line;IF)V",
        at = @At("TAIL")
    )
    private static void skydreams$drawJumpHighlight(
        int baseBottomY,
        int lineHeight,
        ChatComponent.ChatGraphicsAccess graphicsAccess,
        int chatWidth,
        float bgOpacity,
        GuiMessage.Line line,
        int lineIndex,
        float lineAlpha,
        CallbackInfo ci
    ) {
        float flash = InGameChatManager.INSTANCE.getHighlightAlpha(line);
        if (flash <= 0.01f) return;
        int yBottom = baseBottomY - lineIndex * lineHeight;
        int yTop = yBottom - lineHeight;
        int bgA = Math.min(255, Math.max(0, Math.round(flash * 120.0f * lineAlpha)));
        int stripeA = Math.min(255, Math.max(0, Math.round(flash * 255.0f * lineAlpha)));
        if (bgA > 0) {
            graphicsAccess.fill(-4, yTop, chatWidth + 8, yBottom, (bgA << 24) | 0xD9A426);
        }
        if (stripeA > 0) {
            graphicsAccess.fill(-4, yTop, -2, yBottom, (stripeA << 24) | 0xFFD155);
        }
    }
}
