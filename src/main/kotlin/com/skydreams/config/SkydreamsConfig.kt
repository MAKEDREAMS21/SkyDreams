package com.skydreams.config

import com.skydreams.SkydreamsMod
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import java.nio.file.Path

@Serializable
enum class UiStyle(val label: String) {
    CLASSIC("Classic"),
    MODERN("Modern"),
}

@Serializable
data class ConfigData(
    var enabled: Boolean = true,
    var uiStyle: UiStyle = UiStyle.MODERN,
    var showGlobalInSubTabs: Boolean = true,
    var ironmanMode: Boolean = false,
    var completedSetupTutorial: Boolean = false,
)

object SkydreamsConfig {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val configPath: Path
        get() = FabricLoader.getInstance().configDir.resolve("${SkydreamsMod.MOD_ID}.json")

    var data: ConfigData = ConfigData()
        private set

    fun load() {
        val path = configPath
        if (!Files.exists(path)) {
            data = ConfigData()
            save()
            return
        }

        try {
            val content = Files.readString(path)
            data = json.decodeFromString<ConfigData>(content)
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to load SkyDreams config, using defaults.", e)
            data = ConfigData()
        }
    }

    fun save() {
        val path = configPath
        try {
            Files.createDirectories(path.parent)
            Files.writeString(path, json.encodeToString(ConfigData.serializer(), data))
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to save SkyDreams config.", e)
        }
    }
}
