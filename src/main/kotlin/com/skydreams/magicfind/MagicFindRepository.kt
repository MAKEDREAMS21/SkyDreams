package com.skydreams.magicfind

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
data class ShardDef(
    val id: String,
    val attributeName: String,
    val shardName: String,
    val maxLevel: Int = 10,
    val mfPerLevel: Double = 0.5,
    val condition: String = "",
    val sections: List<String> = emptyList(),
    val matchKeywords: List<String> = emptyList(),
)

@Serializable
data class AccessoryTierDef(
    val skyblockId: String,
    val name: String,
    val magicFind: Double,
)

@Serializable
data class AccessoryLineDef(
    val id: String,
    val name: String,
    val condition: String = "Global",
    val sections: List<String> = emptyList(),
    val tiers: List<AccessoryTierDef> = emptyList(),
)

@Serializable
data class MagicFindConstants(
    val magicFindCap: Int = 500,
    val lootingMaxLevel: Int = 7,
    val lootingMfByLevel: List<Double> = listOf(0.0, 2.5, 5.0, 7.5, 10.0, 15.0, 20.0, 25.0),
    val beaconMaxTier: Int = 5,
    val beaconMfPerTier: Double = 0.5,
    val beaconScorchedBonus: Double = 0.5,
    val beaconMaxMf: Double = 3.0,
    val boosterCookieMf: Double = 10.0,
    val godPotionMf: Double = 10.0,
    val centuryCakeMf: Double = 1.0,
    val celestialMasonJarMf: Double = 1.0,
    val extremelyRealShurikenMf: Double = 5.0,
    val elizabethMaxLevel: Int = 5,
    val divineGiftConsumableMax: Int = 5,
    val dianasBookshelfMf: Double = 1.0,
    val necronsLadderMf: Double = 1.0,
    val petScoreMaxMf: Double = 13.0,
    val combatMaxLevel: Int = 60,
    val combatMaxMf: Double = 20.0,
    val bobbinTimeMaxMf: Double = 20.0,
    val magmaLordMfPerPiece: Double = 2.5,
    val habaneroTacticsMaxMf: Double = 20.0,
    val wolfFurMixinMf: Double = 5.0,
)

@Serializable
data class MagicFindRepoData(
    val schemaVersion: Int = 2,
    val dataVersion: Int = 1,
    val skyblockPatch: String = "0.27.3",
    val shards: List<ShardDef> = emptyList(),
    val accessoryLines: List<AccessoryLineDef> = emptyList(),
    val constants: MagicFindConstants = MagicFindConstants(),
    val defaultSkullTextures: Map<String, String> = emptyMap(),
)

object MagicFindRepository {
    private const val REMOTE_URL =
        "https://raw.githubusercontent.com/MAKEDREAMS21/SkyDreams/main/data/magic_find.json"
    private const val BUNDLED_RESOURCE = "/assets/skydreams/data/magic_find.json"

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    private val cachePath: Path
        get() = FabricLoader.getInstance().configDir.resolve("${SkydreamsMod.MOD_ID}_repo_cache.json")

    @Volatile
    var current: MagicFindRepoData = MagicFindRepoData()
        private set

    @Volatile
    var sourceLabel: String = "Bundled"
        private set

    /**
     * Loads bundled (or cached) data synchronously on startup (instant),
     * then checks GitHub ONCE on a background daemon thread with a short timeout.
     * Zero FPS impact during gameplay.
     */
    fun init() {
        loadLocalFallback()
        fetchRemoteAsyncOnce()
    }

    private fun loadLocalFallback() {
        val bundled = readBundled()
        val cached = readCached()
        if (cached != null && bundled != null) {
            // Prefer cached only if same or newer schema and same/newer patch; bundled wins if repo updated locally.
            current = bundled
            sourceLabel = "Bundled (${bundled.skyblockPatch})"
        } else if (bundled != null) {
            current = bundled
            sourceLabel = "Bundled (${bundled.skyblockPatch})"
        } else if (cached != null) {
            current = cached
            sourceLabel = "Cached (${cached.skyblockPatch})"
        }
    }

    private fun readBundled(): MagicFindRepoData? {
        return try {
            val stream = MagicFindRepository::class.java.getResourceAsStream(BUNDLED_RESOURCE) ?: return null
            stream.bufferedReader(Charsets.UTF_8).use { reader ->
                json.decodeFromString<MagicFindRepoData>(reader.readText().removePrefix("\uFEFF"))
            }
        } catch (e: Exception) {
            SkydreamsMod.logger.error("Failed to load bundled magic_find.json", e)
            null
        }
    }

    private fun readCached(): MagicFindRepoData? {
        val path = cachePath
        if (!Files.exists(path)) return null
        return try {
            json.decodeFromString<MagicFindRepoData>(Files.readString(path).removePrefix("\uFEFF"))
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchRemoteAsyncOnce() {
        thread(name = "SkyDreams-RepoSync", isDaemon = true) {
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
                    val parsed = json.decodeFromString<MagicFindRepoData>(response.body().removePrefix("\uFEFF"))
                    if (parsed.shards.isNotEmpty() &&
                        parsed.schemaVersion == current.schemaVersion &&
                        parsed.dataVersion > current.dataVersion
                    ) {
                        current = parsed
                        sourceLabel = "GitHub Live (${parsed.skyblockPatch} r${parsed.dataVersion})"
                        Files.createDirectories(cachePath.parent)
                        Files.writeString(cachePath, response.body())
                        SkydreamsMod.logger.info("Synced SkyDreams Magic Find data (patch {} r{}).", parsed.skyblockPatch, parsed.dataVersion)
                    }
                }
            } catch (e: Exception) {
                // Silent fallback to bundled data (e.g., offline or file not pushed yet)
                SkydreamsMod.logger.debug("Using bundled Magic Find data (remote sync skipped: {}).", e.message)
            }
        }
    }
}
