package com.skydreams.social

import com.skydreams.SkydreamsMod
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import java.nio.file.Path

@Serializable
data class SocialGroup(
    val id: String,
    var name: String,
    val members: MutableSet<String> = mutableSetOf(), // lowercase usernames
)

@Serializable
data class CachedPlayerMeta(
    var username: String = "",
    var rankTag: String = "",
    var nameColor: Int = 0xFF5CE1FF.toInt(),
    var skyblockLevel: Int = -1,
    var lastSeenOnlineMs: Long = 0L,
    var friendsForText: String = "",
    var nickname: String = "",
    var note: String = "",
)

@Serializable
data class SavedChatMessage(
    val sender: String,
    val senderColor: Int,
    val content: String,
    val fromSelf: Boolean,
    val timestamp: String,
    val rankTag: String = "",
)

@Serializable
data class DmHistoryData(
    val threads: MutableMap<String, MutableList<SavedChatMessage>> = mutableMapOf(),
)

@Serializable
data class SocialProfileData(
    val favorites: MutableSet<String> = mutableSetOf(), // lowercase usernames
    val groups: MutableList<SocialGroup> = mutableListOf(),
    val players: MutableMap<String, CachedPlayerMeta> = mutableMapOf(), // key = lowercase username
    val openDmTabs: MutableList<String> = mutableListOf(), // persisted Steam-style open DM tabs across restarts!
)

object SocialProfile {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val profilePath: Path
        get() = FabricLoader.getInstance().configDir.resolve("${SkydreamsMod.MOD_ID}_social.json")

    private val dmHistoryPath: Path
        get() = FabricLoader.getInstance().configDir.resolve("${SkydreamsMod.MOD_ID}_dm_history.json")

    var data: SocialProfileData = SocialProfileData()
        private set

    var dmHistory: DmHistoryData = DmHistoryData()
        private set

    fun load() {
        val path = profilePath
        if (!Files.exists(path)) {
            data = SocialProfileData()
        } else {
            try {
                val raw = Files.readString(path).removePrefix("\uFEFF")
                data = json.decodeFromString<SocialProfileData>(raw)
            } catch (e: Exception) {
                SkydreamsMod.logger.error("Failed to load SkyDreams social profile, resetting.", e)
                data = SocialProfileData()
            }
        }
        loadDmHistory()
    }

    private fun loadDmHistory() {
        val path = dmHistoryPath
        if (!Files.exists(path)) {
            dmHistory = DmHistoryData()
            return
        }
        try {
            val raw = Files.readString(path).removePrefix("\uFEFF")
            dmHistory = json.decodeFromString<DmHistoryData>(raw)
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to load SkyDreams DM history, resetting.", e)
            dmHistory = DmHistoryData()
        }
    }

    @Synchronized
    fun saveDmHistory() {
        val path = dmHistoryPath
        try {
            Files.createDirectories(path.parent)
            Files.writeString(path, json.encodeToString(DmHistoryData.serializer(), dmHistory))
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to save SkyDreams DM history.", e)
        }
    }

    @Synchronized
    fun clearDmHistory() {
        dmHistory = DmHistoryData()
        try {
            Files.deleteIfExists(dmHistoryPath)
        } catch (_: Exception) {
        }
        saveDmHistory()
    }

    @Synchronized
    fun save() {
        val path = profilePath
        try {
            Files.createDirectories(path.parent)
            Files.writeString(path, json.encodeToString(SocialProfileData.serializer(), data))
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to save SkyDreams social profile.", e)
        }
    }

    @Synchronized
    fun getOrCreateMeta(username: String): CachedPlayerMeta {
        val key = username.lowercase()
        return data.players.computeIfAbsent(key) { CachedPlayerMeta(username = username) }.also {
            if (it.username.isBlank()) it.username = username
        }
    }
}
