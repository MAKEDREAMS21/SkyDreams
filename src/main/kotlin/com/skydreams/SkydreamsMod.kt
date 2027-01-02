package com.skydreams

import com.skydreams.command.SkydreamsCommand
import com.skydreams.config.SkydreamsConfig
import com.skydreams.hypixel.HypixelLocationTracker
import com.skydreams.magicfind.BuffAlertHud
import com.skydreams.magicfind.MagicFindProfile
import com.skydreams.magicfind.MagicFindRepository
import com.skydreams.magicfind.MagicFindScanner
import com.skydreams.mining.MiningProfile
import com.skydreams.mining.MiningScanner
import com.skydreams.minion.MinionTracker
import com.skydreams.slayer.SlayerHudRenderer
import com.skydreams.slayer.SlayerProfile
import com.skydreams.slayer.SlayerTracker
import com.skydreams.slayer.SlayerWorldRenderer
import com.skydreams.slayer.TubaTimerTracker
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
        HypixelLocationTracker.init()
        MagicFindRepository.init()
        TrackingRepository.init()
        MagicFindProfile.load()
        MagicFindScanner.init()
        MiningProfile.load()
        MiningScanner.init()
        SlayerProfile.load()
        SlayerTracker.init()
        SlayerWorldRenderer.init()
        TubaTimerTracker.init()
        SlayerHudRenderer.init()
        MinionTracker.init()
        BuffAlertHud.init()
        SocialManager.init()
        InGameChatManager.init()
        DmToastHud.init()
        UpdateChecker.init()
        SkydreamsCommand.init()

        logger.info("$MOD_NAME initialized for Minecraft 26.2.")
    }
}
