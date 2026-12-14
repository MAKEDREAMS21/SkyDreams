package com.skydreams

import com.skydreams.command.SkydreamsCommand
import com.skydreams.config.SkydreamsConfig
import net.fabricmc.api.ClientModInitializer
import org.slf4j.Logger
import org.slf4j.LoggerFactory

object SkydreamsMod : ClientModInitializer {
    const val MOD_ID = "skydreams"
    const val MOD_NAME = "Skydreams"

    val logger: Logger = LoggerFactory.getLogger(MOD_NAME)

    override fun onInitializeClient() {
        SkydreamsConfig.load()
        SkydreamsCommand.init()

        logger.info("$MOD_NAME initialized for Minecraft 26.2.")
    }
}
