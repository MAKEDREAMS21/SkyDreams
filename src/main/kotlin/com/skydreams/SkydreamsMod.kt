package com.skydreams

import com.skydreams.command.SkydreamsCommand
import com.skydreams.config.SkydreamsConfig
import com.skydreams.magicfind.MagicFindProfile
import com.skydreams.magicfind.MagicFindRepository
import com.skydreams.magicfind.MagicFindScanner
import com.skydreams.social.DmToastHud
import com.skydreams.social.InGameChatManager
import com.skydreams.social.SocialManager
import com.skydreams.tracking.TrackingRepository
import com.skydreams.update.UpdateChecker
import net.fabricmc.api.ClientModInitializer
import org.slf4j.Logger
import org.slf4j.LoggerFactory

object SkydreamsMod : ClientModInitializer {
    const val MOD_ID = "skydreams"
    const val MOD_NAME = "SkyDreams"

    val logger: Logger = LoggerFactory.getLogger(MOD_NAME)

    override fun onInitializeClient() {
        SkydreamsConfig.load()
        MagicFindRepository.init()
        TrackingRepository.init()
        MagicFindProfile.load()
        MagicFindScanner.init()
        SocialManager.init()
        InGameChatManager.init()
        DmToastHud.init()
        UpdateChecker.init()
        SkydreamsCommand.init()

        logger.info("$MOD_NAME initialized for Minecraft 26.2.")
    }
}
