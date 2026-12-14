package com.skydreams.hypixel

import com.skydreams.SkydreamsMod
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.hypixel.data.type.GameType
import net.hypixel.modapi.HypixelModAPI
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket

data class SkyBlockLocation(
    val onHypixel: Boolean = false,
    val inSkyBlock: Boolean = false,
    val serverName: String = "",
    val mode: String = "",
    val map: String = "",
)

object HypixelLocationTracker {
    @Volatile
    var location: SkyBlockLocation = SkyBlockLocation()
        private set

    val isInSkyBlock: Boolean
        get() = location.inSkyBlock

    fun init() {
        val modApi = HypixelModAPI.getInstance()
        modApi.subscribeToEventPacket(ClientboundLocationPacket::class.java)
        modApi.createHandler(ClientboundLocationPacket::class.java, ::handleLocationPacket)

        ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
            location = SkyBlockLocation()
        }
    }

    private fun handleLocationPacket(packet: ClientboundLocationPacket) {
        val serverType = packet.serverType.orElse(null)
        val inSkyBlock = serverType == GameType.SKYBLOCK
        val updated = SkyBlockLocation(
            onHypixel = true,
            inSkyBlock = inSkyBlock,
            serverName = packet.serverName,
            mode = packet.mode.orElse(""),
            map = packet.map.orElse(""),
        )
        location = updated
        SkydreamsMod.logger.debug("Hypixel location updated: {}", updated)
    }
}
