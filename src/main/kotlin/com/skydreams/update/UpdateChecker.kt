package com.skydreams.update

import com.skydreams.SkydreamsMod
import com.skydreams.config.SkydreamsConfig
import com.skydreams.config.UpdateStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.util.Util
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

enum class UpdateStatus {
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    DISABLED,
    ERROR,
}

object UpdateChecker {
    const val REPO_URL = "https://github.com/MAKEDREAMS21/SkyDreams"
    const val RELEASES_URL = "https://github.com/MAKEDREAMS21/SkyDreams/releases"
    private const val RELEASES_API_URL = "https://api.github.com/repos/MAKEDREAMS21/SkyDreams/releases?per_page=10"

    private val json = Json { ignoreUnknownKeys = true }
    private val checking = AtomicBoolean(false)

    val currentVersion: String by lazy {
        FabricLoader.getInstance()
            .getModContainer(SkydreamsMod.MOD_ID)
            .map { it.metadata.version.friendlyString }
            .orElse("0.3.0-beta.2")
    }

    @Volatile
    var status: UpdateStatus = UpdateStatus.CHECKING
        private set

    @Volatile
    var latestVersion: String = ""
        private set

    @Volatile
    var latestReleaseUrl: String = RELEASES_URL
        private set

    @Volatile
    var statusDetail: String = "Checking for updates..."
        private set

    fun init() {
        checkAsync(force = false)
    }

    fun checkAsync(force: Boolean = false) {
        val stream = SkydreamsConfig.data.updateStream
        if (stream == UpdateStream.NONE) {
            status = UpdateStatus.DISABLED
            latestVersion = ""
            latestReleaseUrl = RELEASES_URL
            statusDetail = "Update checks disabled (Update Stream: None)"
            return
        }

        if (!force && (status == UpdateStatus.UP_TO_DATE || status == UpdateStatus.UPDATE_AVAILABLE)) return
        if (!checking.compareAndSet(false, true)) return

        status = UpdateStatus.CHECKING
        statusDetail = "Checking GitHub Releases (${stream.label} stream)..."

        thread(name = "SkyDreams-UpdateCheck", isDaemon = true) {
            try {
                val client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .build()
                val req = HttpRequest.newBuilder()
                    .uri(URI.create(RELEASES_API_URL))
                    .timeout(Duration.ofSeconds(6))
                    .header("User-Agent", "SkyDreams-Mod/$currentVersion")
                    .header("Accept", "application/vnd.github+json")
                    .GET()
                    .build()

                val resp = client.send(req, HttpResponse.BodyHandlers.ofString())
                if (resp.statusCode() != 200) {
                    status = UpdateStatus.ERROR
                    statusDetail = "Could not reach GitHub (HTTP ${resp.statusCode()})"
                    return@thread
                }

                val releases = json.parseToJsonElement(resp.body()).jsonArray
                var bestVer: String? = null
                var bestUrl: String = RELEASES_URL

                for (el in releases) {
                    val obj = el.jsonObject
                    val draft = obj["draft"]?.jsonPrimitive?.booleanOrNull == true
                    if (draft) continue

                    val prerelease = obj["prerelease"]?.jsonPrimitive?.booleanOrNull == true
                    val rawTag = obj["tag_name"]?.jsonPrimitive?.content?.trim().orEmpty()
                    val cleanVer = rawTag.removePrefix("v").removePrefix("V")
                    if (cleanVer.isBlank()) continue

                    val isPre = prerelease ||
                        cleanVer.contains("alpha", ignoreCase = true) ||
                        cleanVer.contains("beta", ignoreCase = true) ||
                        cleanVer.contains("rc", ignoreCase = true)

                    if (stream == UpdateStream.FULL && isPre) continue

                    val rawHtmlUrl = obj["html_url"]?.jsonPrimitive?.content?.trim().orEmpty()
                    val htmlUrl = if (isTrustedRepoUrl(rawHtmlUrl)) rawHtmlUrl else RELEASES_URL
                    if (bestVer == null || compareVersions(cleanVer, bestVer) > 0) {
                        bestVer = cleanVer
                        bestUrl = htmlUrl
                    }
                }

                if (bestVer == null) {
                    status = UpdateStatus.UP_TO_DATE
                    latestVersion = currentVersion
                    latestReleaseUrl = RELEASES_URL
                    statusDetail = if (stream == UpdateStream.FULL) {
                        "No stable release published yet — you're on $currentVersion"
                    } else {
                        "You are up to date!"
                    }
                } else {
                    latestVersion = bestVer
                    latestReleaseUrl = bestUrl
                    val cmp = compareVersions(bestVer, currentVersion)
                    if (cmp > 0) {
                        status = UpdateStatus.UPDATE_AVAILABLE
                        statusDetail = "Update available: $currentVersion ➜ $bestVer"
                    } else {
                        status = UpdateStatus.UP_TO_DATE
                        statusDetail = "Up to date (latest ${stream.label}: $bestVer)"
                    }
                }
            } catch (e: Exception) {
                SkydreamsMod.logger.debug("SkyDreams update check failed: {}", e.message)
                status = UpdateStatus.ERROR
                statusDetail = "Offline or GitHub unreachable — click Check to retry"
            } finally {
                checking.set(false)
            }
        }
    }

    /**
     * Strict allowlist: only permits HTTPS links directly under the official SkyDreams GitHub repo.
     */
    private fun isTrustedRepoUrl(url: String): Boolean {
        if (url.isBlank() || url.contains("..")) return false
        return try {
            val uri = URI.create(url)
            val path = uri.path ?: return false
            uri.scheme.equals("https", ignoreCase = true) &&
                uri.host.equals("github.com", ignoreCase = true) &&
                (path == "/MAKEDREAMS21/SkyDreams" || path.startsWith("/MAKEDREAMS21/SkyDreams/"))
        } catch (_: Exception) {
            false
        }
    }

    fun openUrl(url: String) {
        if (!isTrustedRepoUrl(url)) {
            SkydreamsMod.logger.warn("Blocked untrusted URL open request: {}", url)
            return
        }
        try {
            Util.getPlatform().openUri(url)
        } catch (e: Exception) {
            SkydreamsMod.logger.warn("Failed to open URL {}: {}", url, e.message)
        }
    }

    /**
     * Semantic version comparison supporting prereleases:
     * e.g., 0.3.0-alpha.1 < 0.3.0-beta.1 < 0.3.0-beta.2 < 0.3.0 < 0.3.1
     */
    fun compareVersions(a: String, b: String): Int {
        val pa = parseVersion(a)
        val pb = parseVersion(b)
        val maxCore = maxOf(pa.core.size, pb.core.size)
        for (i in 0 until maxCore) {
            val va = pa.core.getOrElse(i) { 0 }
            val vb = pb.core.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        if (pa.preRank != pb.preRank) return pa.preRank.compareTo(pb.preRank)
        return pa.preNum.compareTo(pb.preNum)
    }

    private data class ParsedVersion(val core: List<Int>, val preRank: Int, val preNum: Int)

    private fun parseVersion(raw: String): ParsedVersion {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        val parts = cleaned.split("-", limit = 2)
        val core = parts[0].split(".").map { it.toIntOrNull() ?: 0 }
        if (parts.size < 2 || parts[1].isBlank()) {
            // Stable release outranks any alpha/beta/rc of the same core version
            return ParsedVersion(core, preRank = 10, preNum = 0)
        }
        val pre = parts[1].lowercase()
        val rank = when {
            pre.startsWith("alpha") -> 1
            pre.startsWith("beta") -> 2
            pre.startsWith("rc") -> 3
            else -> 4
        }
        val num = Regex("(\\d+)").find(pre)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return ParsedVersion(core, preRank = rank, preNum = num)
    }
}
