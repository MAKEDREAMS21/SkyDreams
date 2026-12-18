package com.skydreams.tracking

import com.skydreams.SkydreamsMod
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.fabricmc.loader.api.FabricLoader
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import kotlin.concurrent.thread

@Serializable
data class TrackingShardDef(
    val id: String,
    val attributeName: String,
    val shardName: String,
    val rarity: String = "RARE",
    val maxLevel: Int = 10,
    val trackingPerLevel: Double = 0.5,
    val isGlobal: Boolean = false,
    val isMultiplier: Boolean = false,
    val multiplierPercentPerLevel: Double = 0.0,
    val condition: String = "",
    val sections: List<String> = emptyList(),
    val matchKeywords: List<String> = emptyList(),
    val bzProductId: String = "",
    val ironmanGuide: String = "",
)

@Serializable
data class TrackingRepoData(
    val schemaVersion: Int = 1,
    val dataVersion: Int = 1,
    val skyblockPatch: String = "0.27.3",
    val shards: List<TrackingShardDef> = emptyList(),
    val defaultSkullTextures: Map<String, String> = emptyMap(),
)

object TrackingRepository {
    private const val REMOTE_URL =
        "https://raw.githubusercontent.com/MAKEDREAMS21/SkyDreams/main/data/tracking.json"
    private const val BUNDLED_RESOURCE = "/assets/skydreams/data/tracking.json"

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    private val cachePath: Path
        get() = FabricLoader.getInstance().configDir.resolve("${SkydreamsMod.MOD_ID}_tracking_repo_cache.json")

    @Volatile
    var current: TrackingRepoData = TrackingRepoData()
        private set

    @Volatile
    var sourceLabel: String = "Bundled"
        private set

    fun init() {
        loadLocalFallback()
        fetchRemoteAsyncOnce()
    }

    private fun loadLocalFallback() {
        val bundled = readBundled()
        val cached = readCached()
        if (bundled != null) {
            current = bundled
            sourceLabel = "Bundled (${bundled.skyblockPatch})"
        } else if (cached != null) {
            current = cached
            sourceLabel = "Cached (${cached.skyblockPatch})"
        }
    }

    private fun readBundled(): TrackingRepoData? {
        return try {
            val stream = TrackingRepository::class.java.getResourceAsStream(BUNDLED_RESOURCE) ?: return null
            stream.bufferedReader(Charsets.UTF_8).use { reader ->
                json.decodeFromString<TrackingRepoData>(reader.readText().removePrefix("\uFEFF"))
            }
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to load bundled tracking.json", e)
            null
        }
    }

    private fun readCached(): TrackingRepoData? {
        val path = cachePath
        if (!Files.exists(path)) return null
        return try {
            json.decodeFromString<TrackingRepoData>(Files.readString(path).removePrefix("\uFEFF"))
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchRemoteAsyncOnce() {
        thread(name = "SkyDreams-TrackingRepoSync", isDaemon = true) {
            try {
                val client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(4))
                    .build()
                val request = HttpRequest.newBuilder()
                    .uri(URI.create(REMOTE_URL))
                    .timeout(Duration.ofSeconds(4))
                    .header("User-Agent", "SkyDreams-Mod")
                    .GET()
                    .build()

                val response = client.send(request, HttpResponse.BodyHandlers.ofString())
                if (response.statusCode() == 200) {
                    val parsed = json.decodeFromString<TrackingRepoData>(response.body().removePrefix("\uFEFF"))
                    if (parsed.shards.isNotEmpty() &&
                        parsed.schemaVersion == current.schemaVersion &&
                        parsed.dataVersion > current.dataVersion
                    ) {
                        current = parsed
                        sourceLabel = "GitHub Live (${parsed.skyblockPatch} r${parsed.dataVersion})"
                        Files.createDirectories(cachePath.parent)
                        Files.writeString(cachePath, response.body())
                        SkydreamsMod.logger.info("Synced SkyDreams Tracking data (patch {} r{}).", parsed.skyblockPatch, parsed.dataVersion)
                    }
                }
            } catch (e: Exception) {
                SkydreamsMod.logger.debug("Using bundled Tracking data (remote sync skipped: {}).", e.message)
            }
        }
    }
}
