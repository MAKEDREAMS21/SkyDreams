package com.skydreams.magicfind

import com.skydreams.SkydreamsMod
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

data class MagicFindUpgrade(
    val entry: MagicFindEntry,
    val mfGain: Double,
    val totalCostCoins: Double?,
    val coinsPerMf: Double?,
    val priceSource: String, // "Bazaar", "Auction", or "Grind / NPC"
    val costSummary: String,
    val ironmanGuide: String,
)

/**
 * Zero-lag on-demand price service for the Upgrades tab.
 * Never polls in the background — only fetches once when the Upgrades tab is opened (cached 10 minutes).
 */
object MagicFindPriceService {
    private const val BAZAAR_URL = "https://api.hypixel.net/v2/skyblock/bazaar"
    private const val LOWEST_BIN_PRIMARY = "https://lb.tricked.pro/lowestbins.json"
    private const val LOWEST_BIN_FALLBACK = "https://hysky.de/api/auctions/lowestbins"
    private const val CACHE_TTL_MS = 10L * 60_000L

    private val json = Json { ignoreUnknownKeys = true }

    private val bazaarBuyPrices = ConcurrentHashMap<String, Double>()
    private val lowestBinPrices = ConcurrentHashMap<String, Double>()

    @Volatile
    var lastFetchMs: Long = 0L
        private set

    @Volatile
    var statusMessage: String = "Prices not loaded yet"
        private set

    private val fetching = AtomicBoolean(false)

    val isLoading: Boolean
        get() = fetching.get()

    val hasPrices: Boolean
        get() = bazaarBuyPrices.isNotEmpty() || lowestBinPrices.isNotEmpty()

    fun ensureLoadedAsync(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && hasPrices && (now - lastFetchMs) < CACHE_TTL_MS) return
        if (!fetching.compareAndSet(false, true)) return

        statusMessage = "Loading live Bazaar & AH prices..."
        thread(name = "SkyDreams-PriceFetch", isDaemon = true) {
            try {
                val client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(6))
                    .build()

                val bzCount = fetchBazaar(client)
                val ahCount = fetchLowestBins(client)

                lastFetchMs = System.currentTimeMillis()
                statusMessage = if (bzCount > 0 || ahCount > 0) {
                    "Live prices loaded (BZ + AH)"
                } else {
                    "Could not reach price APIs — click Refresh"
                }
            } catch (e: Exception) {
                SkydreamsMod.logger.warn("SkyDreams price fetch failed: {}", e.message)
                statusMessage = "Price fetch failed — click Refresh"
            } finally {
                fetching.set(false)
            }
        }
    }

    private fun fetchBazaar(client: HttpClient): Int {
        return try {
            val req = HttpRequest.newBuilder()
                .uri(URI.create(BAZAAR_URL))
                .timeout(Duration.ofSeconds(8))
                .header("User-Agent", "SkyDreams-Mod")
                .GET()
                .build()
            val resp = client.send(req, HttpResponse.BodyHandlers.ofString())
            if (resp.statusCode() != 200) return 0

            val root = json.parseToJsonElement(resp.body()).jsonObject
            val products = root["products"]?.jsonObject ?: return 0
            var count = 0
            for ((productId, element) in products) {
                val qs = element.jsonObject["quick_status"]?.jsonObject ?: continue
                val buyPrice = qs["buyPrice"]?.jsonPrimitive?.doubleOrNull ?: continue
                if (buyPrice > 0.0) {
                    bazaarBuyPrices[productId.uppercase()] = buyPrice
                    count++
                }
            }
            count
        } catch (e: Exception) {
            SkydreamsMod.logger.debug("Bazaar fetch error: {}", e.message)
            0
        }
    }

    private fun fetchLowestBins(client: HttpClient): Int {
        for (url in listOf(LOWEST_BIN_PRIMARY, LOWEST_BIN_FALLBACK)) {
            try {
                val req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .header("User-Agent", "SkyDreams-Mod")
                    .GET()
                    .build()
                val resp = client.send(req, HttpResponse.BodyHandlers.ofString())
                if (resp.statusCode() != 200) continue

                val root = json.parseToJsonElement(resp.body()).jsonObject
                var count = 0
                for ((itemId, valueEl) in root) {
                    val price = valueEl.jsonPrimitive.doubleOrNull ?: continue
                    if (price > 0.0) {
                        lowestBinPrices[itemId.uppercase()] = price
                        count++
                    }
                }
                if (count > 0) return count
            } catch (e: Exception) {
                SkydreamsMod.logger.debug("LowestBIN fetch error ({}): {}", url, e.message)
            }
        }
        return 0
    }

    fun lookupBazaar(vararg ids: String): Double? {
        for (id in ids) {
            val p = bazaarBuyPrices[id.uppercase()]
            if (p != null && p > 0.0) return p
        }
        return null
    }

    fun lookupAuction(vararg ids: String): Double? {
        for (id in ids) {
            val p = lowestBinPrices[id.uppercase()]
            if (p != null && p > 0.0) return p
        }
        return null
    }

    fun buildUpgrades(entries: List<MagicFindEntry>): List<MagicFindUpgrade> {
        val result = mutableListOf<MagicFindUpgrade>()

        for (entry in entries) {
            if (entry.status == CheckStatus.OBTAINED) continue
            val mfGain = (entry.maxMf - entry.currentMf).coerceAtLeast(0.0)
            if (mfGain <= 0.01) continue

            val qty = entry.upgradeQuantity.coerceAtLeast(1)
            val bzUnit = if (entry.bzProductIds.isNotEmpty()) lookupBazaar(*entry.bzProductIds.toTypedArray()) else null
            val ahUnit = if (entry.ahItemIds.isNotEmpty()) lookupAuction(*entry.ahItemIds.toTypedArray()) else null

            val totalCost: Double?
            val source: String
            val summary: String

            when {
                bzUnit != null -> {
                    totalCost = bzUnit * qty
                    source = "Bazaar"
                    summary = if (qty > 1) {
                        "${formatCoins(totalCost)} (${qty}x ${formatCoins(bzUnit)})"
                    } else {
                        "${formatCoins(totalCost)} (BZ)"
                    }
                }
                ahUnit != null -> {
                    totalCost = ahUnit * qty
                    source = "Auction"
                    summary = if (qty > 1) {
                        "${formatCoins(totalCost)} (${qty}x ${formatCoins(ahUnit)})"
                    } else {
                        "${formatCoins(totalCost)} (AH)"
                    }
                }
                else -> {
                    totalCost = null
                    source = "Grind / NPC"
                    summary = entry.ironmanGuide
                }
            }

            val perMf = if (totalCost != null && mfGain > 0.0) totalCost / mfGain else null
            result += MagicFindUpgrade(
                entry = entry,
                mfGain = mfGain,
                totalCostCoins = totalCost,
                coinsPerMf = perMf,
                priceSource = source,
                costSummary = summary,
                ironmanGuide = entry.ironmanGuide,
            )
        }

        return result
    }

    fun formatCoins(coins: Double): String = when {
        coins >= 1_000_000_000.0 -> String.format(Locale.US, "%.2fB", coins / 1_000_000_000.0)
        coins >= 1_000_000.0 -> String.format(Locale.US, "%.1fM", coins / 1_000_000.0)
        coins >= 1_000.0 -> String.format(Locale.US, "%.0fK", coins / 1_000.0)
        else -> String.format(Locale.US, "%.0f", coins)
    }
}
