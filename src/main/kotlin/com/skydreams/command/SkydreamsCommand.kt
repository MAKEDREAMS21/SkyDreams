package com.skydreams.command

import com.mojang.brigadier.CommandDispatcher
import com.skydreams.ui.OverlayPositionScreen
import com.skydreams.ui.SkydreamsScreen
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.ClientCommands
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.minecraft.client.gui.screens.Screen

object SkydreamsCommand {
    private var pendingScreen: Screen? = null

    fun init() {
        ClientTickEvents.END_CLIENT_TICK.register { client ->
            val screen = pendingScreen ?: return@register
            pendingScreen = null
            client.gui.setScreen(screen)
        }

        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            register(dispatcher, "skydreams")
            register(dispatcher, "sd")
        }
    }

    fun openDeferred(screen: Screen) {
        pendingScreen = screen
    }

    private fun register(dispatcher: CommandDispatcher<FabricClientCommandSource>, rootName: String) {
        dispatcher.register(
            ClientCommands.literal(rootName)
                .executes {
                    openDeferred(SkydreamsScreen())
                    1
                }
                .then(
                    ClientCommands.literal("gui")
                        .executes {
                            openDeferred(OverlayPositionScreen(parent = null))
                            1
                        },
                ),
        )
    }
}
