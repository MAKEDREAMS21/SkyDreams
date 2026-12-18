package com.skydreams.social

import com.skydreams.SkydreamsMod
import net.fabricmc.loader.api.FabricLoader

data class EmojiEntry(
    val code: String,          // e.g. ":fire:" or "<3"
    val alias: String,         // e.g. "fire" (without colons, for clean non-replaced labels)
    val displayName: String,   // e.g. "Fire"
    val display: String,       // Rendered preview string (RFU FontMixin turns ":fire:" into full-color sprite!)
    val insertText: String,    // Text inserted into chat box (Hypixel-safe shortcode)
    val isHypixel: Boolean,
    val keywords: String = "",
)

/**
 * Hypixel-safe emote catalog for the Social chat picker & live :shortcode autocomplete.
 * - Dynamically loads ALL emotes from RiccioFishingUtils (RFU) when RFU is installed (rendered in full color by RFU!).
 * - Always includes Hypixel's official built-in chat emotes (works even without RFU).
 * - Zero broken 4-byte Unicode emojis that Hypixel chat strips.
 */
object SocialEmojis {
    val hypixelEmojis: List<EmojiEntry> = listOf(
        EmojiEntry("<3", "<3", "Heart", "❤", "<3", true, "heart love"),
        EmojiEntry(":star:", "star", "Star", "✮", ":star:", true, "hypixel star"),
        EmojiEntry(":yes:", "yes", "Yes", "✔", ":yes:", true, "check tick"),
        EmojiEntry(":no:", "no", "No", "✖", ":no:", true, "cross x"),
        EmojiEntry(":java:", "java", "Java", "☕", ":java:", true, "coffee cup"),
        EmojiEntry(":arrow:", "arrow", "Arrow", "➜", ":arrow:", true, "right"),
        EmojiEntry(":shrug:", "shrug", "Shrug", "¯\\_(ツ)_/¯", ":shrug:", true, "idk"),
        EmojiEntry(":tableflip:", "tableflip", "Tableflip", "(╯°□°）╯︵ ┻━┻", ":tableflip:", true, "rage flip"),
        EmojiEntry("o/", "o/", "Wave", "( ﾟ◡ﾟ)/", "o/", true, "wave hi hello"),
        EmojiEntry(":totem:", "totem", "Totem", "☉_☉", ":totem:", true, "stare"),
        EmojiEntry(":typing:", "typing", "Typing", "✎...", ":typing:", true, "write"),
        EmojiEntry(":snail:", "snail", "Snail", "@'-'", ":snail:", true, "slow"),
        EmojiEntry(":thinking:", "thinking", "Thinking", "(0.o?)", ":thinking:", true, "hmm"),
        EmojiEntry(":gimme:", "gimme", "Gimme", "༼つ◕_◕༽つ", ":gimme:", true, "give"),
        EmojiEntry(":wizard:", "wizard", "Wizard", "('-')⊃━☆", ":wizard:", true, "magic mage"),
        EmojiEntry(":pvp:", "pvp", "PvP", "⚔", ":pvp:", true, "fight sword"),
        EmojiEntry(":peace:", "peace", "Peace", "✌", ":peace:", true, "gg bye"),
        EmojiEntry(":oof:", "oof", "OOF", "OOF", ":oof:", true, "rip dead"),
        EmojiEntry(":puffer:", "puffer", "Puffer", "<('O')>", ":puffer:", true, "fish"),
        EmojiEntry(":cute:", "cute", "Cute", "(✿◠‿◠)", ":cute:", true, "flower happy"),
        EmojiEntry(":hype:", "hype", "Hype", "ヽ(^◇^*)/", ":hype:", true, "yay"),
        EmojiEntry(":cat:", "cat", "Cat", "=＾●⋏●＾=", ":cat:", true, "meow kitty"),
        EmojiEntry(":dog:", "dog", "Dog", "(ᵔᴥᵔ)", ":dog:", true, "woof puppy"),
        EmojiEntry(":sloth:", "sloth", "Sloth", "(･⊝･)", ":sloth:", true, "hypixel"),
        EmojiEntry(":dj:", "dj", "DJ", "ヽ(⌐■_■)ノ♪", ":dj:", true, "music party"),
        EmojiEntry(":yey:", "yey", "Yey", "ヽ(◕◡◕)ﾉ", ":yey:", true, "yay happy"),
        EmojiEntry(":snow:", "snow", "Snow", "☃", ":snow:", true, "snowman winter"),
        EmojiEntry(":123:", "123", "123", "123", ":123:", true, "numbers"),
    )

    @Volatile
    private var rfuLoadedAttempted = false

    @Volatile
    private var cachedRfuEmojis: List<EmojiEntry> = emptyList()

    val isRfuInstalled: Boolean
        get() = FabricLoader.getInstance().isModLoaded("rfu")

    /**
     * Dynamically reads RFU's loaded Emoji.EMOJIS list (read-only optional mod integration).
     * Never requires RFU as a hard dependency and stays 100% synced with RFU's own emoji pack!
     */
    fun rfuEmojis(): List<EmojiEntry> {
        if (!isRfuInstalled) return emptyList()
        if (rfuLoadedAttempted && cachedRfuEmojis.isNotEmpty()) return cachedRfuEmojis
        rfuLoadedAttempted = true
        return try {
            val emojiObjClass = Class.forName("cloud.glitchdev.rfu.constants.text.Emoji")
            val instance = emojiObjClass.getField("INSTANCE").get(null)
            val getEmojis = emojiObjClass.getMethod("getEMOJIS")
            val rawList = getEmojis.invoke(instance) as? List<*> ?: return emptyList()

            val parsed = mutableListOf<EmojiEntry>()
            val seenCodes = mutableSetOf<String>()
            for (item in rawList) {
                if (item == null) continue
                val cls = item.javaClass
                val primaryAlias = (cls.getMethod("getPrimaryAlias").invoke(item) as? String)?.trim().orEmpty()
                val aliases = (cls.getMethod("getAliases").invoke(item) as? List<*>)
                    ?.mapNotNull { (it as? String)?.trim()?.takeIf(String::isNotEmpty) }
                    .orEmpty()
                val customTriggers = (cls.getMethod("getCustomTriggers").invoke(item) as? List<*>)
                    ?.mapNotNull { (it as? String)?.trim()?.takeIf(String::isNotEmpty) }
                    .orEmpty()
                val displayName = (cls.getMethod("getDisplayName").invoke(item) as? String)?.trim().orEmpty()
                val category = (cls.getMethod("getCategory").invoke(item) as? String)?.trim().orEmpty()

                val chosenAlias = primaryAlias.ifBlank { aliases.firstOrNull().orEmpty() }
                val code = if (chosenAlias.isNotBlank()) ":$chosenAlias:" else customTriggers.firstOrNull().orEmpty()
                if (code.isBlank() || !seenCodes.add(code.lowercase())) continue

                val keywords = (aliases + customTriggers + listOf(displayName, category))
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(" ")

                parsed += EmojiEntry(
                    code = code,
                    alias = chosenAlias.ifBlank { code },
                    displayName = displayName.ifBlank { chosenAlias.ifBlank { code } },
                    display = code, // RFU's FontMixin automatically renders ":alias:" as the full-color RFU sprite!
                    insertText = code,
                    isHypixel = false,
                    keywords = keywords,
                )
            }
            cachedRfuEmojis = parsed
            SkydreamsMod.logger.info("SkyDreams loaded {} emotes from RiccioFishingUtils (RFU).", parsed.size)
            parsed
        } catch (e: Exception) {
            SkydreamsMod.logger.debug("Optional RFU emote bridge unavailable: {}", e.message)
            emptyList()
        }
    }

    fun allAvailable(): List<EmojiEntry> {
        val rfu = rfuEmojis()
        if (rfu.isEmpty()) return hypixelEmojis
        val rfuCodes = rfu.mapTo(mutableSetOf()) { it.code.lowercase() }
        return rfu + hypixelEmojis.filter { it.code.lowercase() !in rfuCodes }
    }

    /**
     * Extracts trailing `:query` token from an input box if user is typing a shortcode (e.g. "hey :fi" -> ":fi").
     */
    fun extractTrailingShortcode(text: String): String? {
        if (text.isEmpty()) return null
        val lastSpace = text.lastIndexOf(' ')
        val token = if (lastSpace >= 0) text.substring(lastSpace + 1) else text
        if (token.length >= 2 && token.startsWith(":") && !token.endsWith(":")) {
            val body = token.substring(1)
            if (body.all { it.isLetterOrDigit() || it == '_' || it == '-' }) return token
        }
        return null
    }

    fun suggest(shortcodeQuery: String, limit: Int = 6): List<EmojiEntry> {
        val q = shortcodeQuery.lowercase().removePrefix(":")
        if (q.isEmpty()) return emptyList()
        val pool = allAvailable()
        val prefixMatches = pool.filter { it.alias.startsWith(q, ignoreCase = true) }
        val containsMatches = pool.filter { entry ->
            entry !in prefixMatches &&
                (entry.alias.contains(q, ignoreCase = true) || entry.keywords.contains(q, ignoreCase = true))
        }
        return (prefixMatches + containsMatches).take(limit)
    }
}
