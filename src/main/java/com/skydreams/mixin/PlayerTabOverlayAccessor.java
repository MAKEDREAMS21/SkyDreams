package com.skydreams.mixin;

import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Pure read-only accessor for the Tab List footer/header (used to read SkyBlock Cookie & God Potion status).
 * Does not modify any vanilla Minecraft behavior.
 */
@Mixin(PlayerTabOverlay.class)
public interface PlayerTabOverlayAccessor {
    @Accessor("footer")
    Component skydreams$getFooter();

    @Accessor("header")
    Component skydreams$getHeader();
}
