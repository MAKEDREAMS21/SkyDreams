package com.skydreams.social

import com.skydreams.SkydreamsMod
import com.skydreams.command.SkydreamsCommand
import com.skydreams.config.SkydreamsConfig
import com.skydreams.ui.SkydreamsScreen
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Style
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.ResolvableProfile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Optional
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

enum class SocialPresence(val label: String, val dotColor: Int, val sortRank: Int) {
    ONLINE("Online", 0xFF55FF7F.toInt(), 0),
    AWAY("Limbo / AFK", 0xFFFFD155.toInt(), 1),
    OFFLINE("Offline", 0xFFFF5F5F.toInt(), 2),
}

enum class SocialSubTab(val label: String) {
    FAVORITES("Favorites"),
    FRIENDS("Friends"),
    GUILD("Guild"),
    GROUPS("Groups"),
}

enum class SocialSortMode(val label: String) {
    STATUS("Online First"),
    ALPHABETICAL("A–Z"),
    OFFLINE_RECENT("Offline: Recent"),
    OFFLINE_OLDEST("Offline: Oldest"),
}

data class FriendEntry(
    val username: String,
    val rankTag: String = "",
    val nameColor: Int = 0xFF5CE1FF.toInt(),
    val skyblockLevel: Int = -1,
    val presence: SocialPresence = SocialPresence.OFFLINE,
    val location: String = "Offline",
    val lastSeenOnlineMs: Long = 0L,
    val friendsForText: String = "",
    val pageIndex: Int = 1,
    val lastUpdatedMs: Long = System.currentTimeMillis(),
)

data class GuildMemberEntry(
    val username: String,
    val rankTag: String = "",
    val guildRank: String = "Member",
    val nameColor: Int = 0xFFD8E2F4.toInt(),
    val skyblockLevel: Int = -1,
    val presence: SocialPresence = SocialPresence.OFFLINE,
    val lastSeenOnlineMs: Long = 0L,
    val lastUpdatedMs: Long = System.currentTimeMillis(),
)

data class SocialChatMessage(
    val sender: String,
    val senderColor: Int,
    val content: String,
    val fromSelf: Boolean,
    val timestamp: String,
    val rankTag: String = "",
    val mentionsMe: Boolean = false,
    val isSystemNotice: Boolean = false,
)

/**
 * 100% Hypixel-safe client-side Friends & Guild Social manager.
 * - Zero background polling: sends at most ONE vanilla command per user open/click (with smart cooldown).
 * - Parses Hypixel's /fl (including HoverEvent "Last seen X ago" & "Friends for Y"!), /g list, /g online,
 *   DM chat (From/To), Guild chat, passive SkyBlock chat levels ([340] Name), and live joined/left events.
 */
object SocialManager {
    private val FORMATTING_REGEX = Regex("§.")
    private val VALID_USERNAME_REGEX = Regex("^[A-Za-z0-9_]{1,16}$")
    private val UNSAFE_CMD_CHARS = Regex("[\\r\\n\\u0000§]")
    private val DIVIDER_REGEX = Regex("^[\\-━═_=\\s]{8,}$")
    private val FRIENDS_HEADER_REGEX = Regex("Friends\\s*\\(Page\\s*(\\d+)\\s*of\\s*(\\d+)\\)", RegexOption.IGNORE_CASE)
    private val FRIEND_ONLINE_REGEX = Regex("^(?:(\\[[^\\]]+\\])\\s*)?([A-Za-z0-9_]{1,16})\\s+is\\s+(?:currently\\s+)?in\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val FRIEND_OFFLINE_REGEX = Regex("^(?:(\\[[^\\]]+\\])\\s*)?([A-Za-z0-9_]{1,16})\\s+is\\s+currently\\s+offline\\.?$", RegexOption.IGNORE_CASE)
    private val FRIEND_JOIN_LEFT_REGEX = Regex("^Friend\\s*>\\s*(?:(\\[[^\\]]+\\])\\s*)?([A-Za-z0-9_]{1,16})\\s+(joined|left)\\.?$", RegexOption.IGNORE_CASE)

    private val LAST_SEEN_REGEX = Regex("Last seen\\s+(.+?)\\s+ago", RegexOption.IGNORE_CASE)
    private val FRIENDS_FOR_REGEX = Regex("Friends for\\s+(.+)", RegexOption.IGNORE_CASE)
    private val DURATION_WORD_REGEX = Regex("(\\d+|a|an)\\s+(year|yr|month|mo|week|wk|day|hour|hr|minute|min|second|sec)s?", RegexOption.IGNORE_CASE)

    private val LEGACY_COLOR_RGB = mapOf(
        '0' to 0x000000,
        '1' to 0x0000AA,
        '2' to 0x00AA00,
        '3' to 0x00AAAA,
        '4' to 0xAA0000,
        '5' to 0xAA00AA,
        '6' to 0xFFAA00, // MVP++ Gold
        '7' to 0xAAAAAA, // Non Grey
        '8' to 0x555555,
        '9' to 0x5555FF,
        'a' to 0x55FF55, // VIP / VIP+ Green
        'b' to 0x55FFFF, // MVP / MVP+ Aqua
        'c' to 0xFF5555, // YouTube / Admin Red
        'd' to 0xFF55FF, // Light Purple
        'e' to 0xFFFF55, // Yellow
        'f' to 0xFFFFFF, // White
    )

    // Passive SkyBlock public chat level capture: e.g. "[340] [MVP+] Name: ..." or "[340] Name: ..."
    private val SB_CHAT_LEVEL_REGEX = Regex("^\\[(\\d{1,4})\\]\\s*(?:[^\\s\\[]+\\s+)?(?:(\\[[^\\]]+\\])\\s*)?([A-Za-z0-9_]{1,16})\\s*:")

    private val GUILD_NAME_REGEX = Regex("^Guild Name:\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val GUILD_RANK_HEADER_REGEX = Regex("^--\\s*(.+?)\\s*--$")
    private val GUILD_TOTAL_REGEX = Regex("^Total Members:\\s*(\\d+)", RegexOption.IGNORE_CASE)
    private val GUILD_ONLINE_REGEX = Regex("^Online Members:\\s*(\\d+)", RegexOption.IGNORE_CASE)
    private val GUILD_OFFLINE_REGEX = Regex("^Offline Members:\\s*(\\d+)", RegexOption.IGNORE_CASE)
    private val GUILD_JOIN_LEFT_REGEX = Regex("^Guild\\s*>\\s*(?:(\\[[^\\]]+\\])\\s*)?([A-Za-z0-9_]{1,16})\\s+(joined|left)\\.?$", RegexOption.IGNORE_CASE)

    private val DM_REGEX = Regex("^(From|To)\\s+(?:(?:\\[[^\\]]+\\]|[^\\sA-Za-z0-9_]+)\\s+){0,2}([A-Za-z0-9_]{1,16})(?:\\s+[^\\sA-Za-z0-9_:]+)?\\s*:\\s*(.+)$")
    private val GUILD_CHAT_REGEX = Regex("^Guild\\s*>\\s*(?:(\\[[^\\]]+\\])\\s*)?([A-Za-z0-9_]{1,16})(?:\\s*\\[[^\\]]+\\])?:\\s*(.+)$")
    private val OFFICER_CHAT_REGEX = Regex("^Officer\\s*>\\s*(?:(\\[[^\\]]+\\])\\s*)?([A-Za-z0-9_]{1,16})(?:\\s*\\[[^\\]]+\\])?:\\s*(.+)$")
    private val PARTY_CHAT_REGEX = Regex("^Party\\s*>\\s*(?:(\\[[^\\]]+\\])\\s*)?([A-Za-z0-9_]{1,16}):\\s*(.+)$")
    private val COOP_CHAT_REGEX = Regex("^Co-op\\s*>\\s*(?:(\\[[^\\]]+\\])\\s*)?([A-Za-z0-9_]{1,16}):\\s*(.+)$")
    // Matches real Hypixel SkyBlock & Lobby All Chat EVERYWHERE:
    // supports optional timestamp, 0..3 [Tag] prefixes ([340], [Guest], [Owner], [DEAD], [Mage], [MVP++], etc.),
    // SkyBlock emblems before/after name (♲, ⚔, ✿, Ⓑ), and optional guild tags!
    private val ALL_CHAT_REGEX = Regex(
        "^(?:\\[\\d{1,2}:\\d{2}(?::\\d{2})?\\]\\s*)?" +
            "(?:(?:\\[[^\\]]{1,18}\\]|[^\\sA-Za-z0-9_\\[:]+)\\s+){0,4}" +
            "([A-Za-z0-9_]{3,16})" +
            "(?:\\s+[^\\sA-Za-z0-9_\\[:]+|\\s+\\[[^\\]]{1,16}\\])?\\s*:\\s+(.+)$",
    )
    private val BRACKET_TAG_REGEX = Regex("\\[[^\\]]{1,18}\\]")
    private val DM_ERROR_PHRASES = listOf(
        "that player is not online",
        "you cannot message this player",
        "player not found",
        "you cannot message yourself",
        "you must be friends with",
    )
    private val IGNORED_CHAT_TAGS = setOf("[NPC]", "[BOSS]", "[SYSTEM]", "[HYPIXEL]", "[SKYBLOCK]", "[WATCHDOG]", "[AUCTION]", "[BAZAAR]")
    private val IGNORED_CHAT_SENDERS = setOf(
        "tip", "note", "warning", "error", "status", "server", "lobby", "auction", "bazaar",
        "total", "online", "offline", "members", "coins", "purse", "bits", "you", "from", "to",
        "npc", "boss", "guild", "party", "officer", "coop", "friend", "friends", "skyblock",
    )

    private val timeFormat = SimpleDateFormat("HH:mm", Locale.US)

    private val friendsMap = ConcurrentHashMap<String, FriendEntry>()
    private val guildMap = ConcurrentHashMap<String, GuildMemberEntry>()
    private val guildRankOrder = CopyOnWriteArrayList<String>()

    private val dmHistories = ConcurrentHashMap<String, CopyOnWriteArrayList<SocialChatMessage>>()
    private val unreadDmCounts = ConcurrentHashMap<String, Int>()
    private val openDmTabsList = CopyOnWriteArrayList<String>() // Preserves Steam-style open chat tabs across /sd reopens!
    private val guildChatHistory = CopyOnWriteArrayList<SocialChatMessage>()
    private val playerHeadCache = ConcurrentHashMap<String, ItemStack>()

    @Volatile
    var friendsCurrentPage: Int = 0
        private set

    @Volatile
    var friendsTotalPages: Int = 0
        private set

    val loadedFriendPages: MutableSet<Int> = ConcurrentHashMap.newKeySet()

    @Volatile
    var guildName: String = ""
        private set

    @Volatile
    var guildTotalReported: Int = -1
        private set

    @Volatile
    var guildOnlineReported: Int = -1
        private set

    @Volatile
    var guildLoaded: Boolean = false
        private set

    @Volatile
    var friendsLoaded: Boolean = false
        private set

    @Volatile
    var activeDmTarget: String? = null

    @Volatile
    var viewingGuildChat: Boolean = false

    @Volatile
    private var lastUserActivityMs: Long = System.currentTimeMillis()

    private const val IDLE_AFK_TIMEOUT_MS = 15_000L

    fun markUserActivity() {
        lastUserActivityMs = System.currentTimeMillis()
    }

    /**
     * Discord-style active check: ONLY returns true when Minecraft is focused (not alt-tabbed),
     * the user interacted within the last 15s (not AFK), AND they are inside that exact DM tab!
     */
    fun isActivelyViewingDm(username: String): Boolean {
        val target = activeDmTarget ?: return false
        if (!target.equals(username, ignoreCase = true)) return false
        if (!Minecraft.getInstance().isWindowActive) return false
        return (System.currentTimeMillis() - lastUserActivityMs) <= IDLE_AFK_TIMEOUT_MS
    }

    fun isActivelyViewingGuild(): Boolean {
        if (!viewingGuildChat) return false
        if (!Minecraft.getInstance().isWindowActive) return false
        return (System.currentTimeMillis() - lastUserActivityMs) <= IDLE_AFK_TIMEOUT_MS
    }

    @Volatile
    var lastUnreadDmSender: String? = null
        private set

    @Volatile
    var unreadGuildMentions: Int = 0

    @Volatile
    var unreadPartyMentions: Int = 0

    @Volatile
    var unreadAllMentions: Int = 0

    @Volatile
    var latestGuildMentionText: String = ""

    @Volatile
    var latestPartyMentionText: String = ""

    @Volatile
    var latestAllMentionText: String = ""

    @Volatile
    var latestMentionChannel: String = ""

    @Volatile
    var unreadGuildCount: Int = 0

    @Volatile
    private var captureFriendsUntilMs: Long = 0L

    @Volatile
    private var captureGuildUntilMs: Long = 0L

    @Volatile
    private var inFriendsBlock: Boolean = false

    @Volatile
    private var inGuildBlock: Boolean = false

    @Volatile
    private var currentGuildRankHeader: String = "Member"

    @Volatile
    private var lastCommandSentMs: Long = 0L

    @Volatile
    private var lastSentDmTarget: String? = null

    @Volatile
    private var lastSentDmAtMs: Long = 0L

    @Volatile
    private var lastFriendsRefreshMs: Long = 0L

    @Volatile
    private var sendingInternalCommand: Boolean = false

    // Safe rate-limited "Load All" /fl page queue (1 page every 27 ticks = ~1.35s, zero spam!)
    private val loadAllQueue = ArrayDeque<Int>()
    private var loadAllCooldownTicks: Int = 0

    @Volatile
    var isLoadingAllFriends: Boolean = false
        private set

    @Volatile
    var statusNotice: String = ""
        private set

    @Volatile
    var statusNoticeUntilMs: Long = 0L
        private set

    fun init() {
        SocialProfile.load()

        // Restore persistent DM chat history across restarts (just like Discord / Steam!)
        for ((key, savedList) in SocialProfile.dmHistory.threads) {
            val list = dmHistories.computeIfAbsent(key) { CopyOnWriteArrayList() }
            for (m in savedList) {
                list += SocialChatMessage(
                    sender = m.sender,
                    senderColor = m.senderColor,
                    content = m.content,
                    fromSelf = m.fromSelf,
                    timestamp = m.timestamp,
                    rankTag = m.rankTag,
                )
            }
        }

        // Restore persisted Steam-style Open DM Tabs across restarts!
        for (savedTab in SocialProfile.data.openDmTabs) {
            val clean = savedTab.trim()
            if (clean.isNotEmpty() && openDmTabsList.none { it.equals(clean, ignoreCase = true) }) {
                openDmTabsList += clean
            }
        }

        // Seed friends list with saved favorites / cached players so Favorites & Groups appear immediately even before /fl!
        for ((key, meta) in SocialProfile.data.players) {
            if (meta.username.isNotBlank() && (key in SocialProfile.data.favorites || SocialProfile.data.groups.any { key in it.members })) {
                friendsMap[key] = FriendEntry(
                    username = meta.username,
                    rankTag = meta.rankTag,
                    nameColor = meta.nameColor,
                    skyblockLevel = meta.skyblockLevel,
                    presence = SocialPresence.OFFLINE,
                    location = "Offline",
                    lastSeenOnlineMs = meta.lastSeenOnlineMs,
                    friendsForText = meta.friendsForText,
                )
            }
        }

        ClientSendMessageEvents.ALLOW_COMMAND.register { rawCommand ->
            if (sendingInternalCommand || !SkydreamsConfig.data.interceptSocialCommands) {
                return@register true
            }
            handleOutgoingCommand(rawCommand.trim())
        }

        ClientReceiveMessageEvents.ALLOW_GAME.register { message, overlay ->
            if (overlay) return@register true
            handleIncomingGameMessage(message)
        }

        // Lightweight tick handler ONLY active while user clicked "Load All" (idle cost = 1 boolean check)
        ClientTickEvents.END_CLIENT_TICK.register {
            if (!isLoadingAllFriends) return@register
            if (loadAllCooldownTicks > 0) {
                loadAllCooldownTicks--
                return@register
            }
            val next = synchronized(loadAllQueue) {
                while (loadAllQueue.isNotEmpty() && loadAllQueue.first() in loadedFriendPages) {
                    loadAllQueue.removeFirst()
                }
                if (loadAllQueue.isEmpty()) null else loadAllQueue.removeFirst()
            }
            if (next == null) {
                isLoadingAllFriends = false
                setNotice("All $friendsTotalPages Friends pages loaded!")
            } else {
                captureFriendsUntilMs = System.currentTimeMillis() + 5_000L
                inFriendsBlock = false
                setNotice("Loading Friends page $next / $friendsTotalPages...")
                sendInternalCommand(if (next == 1) "fl" else "fl $next")
                loadAllCooldownTicks = 27 // ~1.35s safe spacing between Hypixel /fl commands
            }
        }
    }

    private fun handleOutgoingCommand(cmd: String): Boolean {
        val lower = cmd.lowercase()
        val parts = lower.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return true

        if (parts[0] == "gc" || parts[0] == "gchat") {
            clearGuildMentions()
        } else if (parts[0] == "pc" || parts[0] == "pchat") {
            unreadPartyMentions = 0
        }

        if (parts.size == 1 && (parts[0] == "friends" || parts[0] == "friend")) {
            openSocialScreen(SocialSubTab.FRIENDS)
            requestFriendsPage(1, force = true)
            return false
        }

        val isFl = parts[0] == "fl" && parts.size <= 2
        val isFList = (parts[0] == "f" || parts[0] == "friend" || parts[0] == "friends") &&
            parts.size in 2..3 && parts[1] == "list"
        if (isFl || isFList) {
            val pageArg = if (isFl) parts.getOrNull(1)?.toIntOrNull() else parts.getOrNull(2)?.toIntOrNull()
            if (pageArg == null || pageArg >= 1) {
                captureFriendsUntilMs = System.currentTimeMillis() + 5_000L
                lastFriendsRefreshMs = System.currentTimeMillis()
                inFriendsBlock = false
                openSocialScreen(SocialSubTab.FRIENDS)
                return true
            }
        }

        val isGuildList = (parts[0] == "g" || parts[0] == "guild") &&
            parts.size == 2 && (parts[1] == "list" || parts[1] == "online")
        if (isGuildList) {
            captureGuildUntilMs = System.currentTimeMillis() + 5_000L
            inGuildBlock = false
            openSocialScreen(SocialSubTab.GUILD)
            return true
        }

        return true
    }

    private fun openSocialScreen(subTab: SocialSubTab) {
        SkydreamsCommand.openDeferred(SkydreamsScreen(initialSocialTab = subTab))
    }

    /**
     * Auto-refreshes /fl 1 when opening Social tab if at least 15 seconds passed since last refresh.
     */
    fun autoRefreshFriendsIfStale() {
        val now = System.currentTimeMillis()
        if (!friendsLoaded || (now - lastFriendsRefreshMs) >= 15_000L) {
            requestFriendsPage(1, force = false)
        }
    }

    fun requestFriendsPage(page: Int = 1, force: Boolean = true): Boolean {
        if (!canSendRateLimitedCommand(quiet = !force)) return false
        val safePage = page.coerceAtLeast(1)
        captureFriendsUntilMs = System.currentTimeMillis() + 5_000L
        if (safePage == 1) lastFriendsRefreshMs = System.currentTimeMillis()
        inFriendsBlock = false
        setNotice("Loading Friends page $safePage...")
        sendInternalCommand(if (safePage == 1) "fl" else "fl $safePage")
        return true
    }

    fun startLoadAllFriends() {
        if (friendsTotalPages <= 1) {
            requestFriendsPage(1, force = true)
            return
        }
        synchronized(loadAllQueue) {
            loadAllQueue.clear()
            for (p in 1..friendsTotalPages) {
                if (p !in loadedFriendPages) {
                    loadAllQueue.addLast(p)
                }
            }
            if (loadAllQueue.isEmpty()) {
                isLoadingAllFriends = false
                setNotice("All $friendsTotalPages pages already loaded!")
                return
            }
        }
        loadAllCooldownTicks = 0
        isLoadingAllFriends = true
    }

    fun stopLoadAllFriends() {
        synchronized(loadAllQueue) { loadAllQueue.clear() }
        isLoadingAllFriends = false
        setNotice("Paused loading Friends pages.")
    }

    fun unloadedFriendPagesCount(): Int {
        if (friendsTotalPages <= 1) return 0
        return (1..friendsTotalPages).count { it !in loadedFriendPages }
    }

    fun requestGuildList(onlineOnly: Boolean = false): Boolean {
        if (!canSendRateLimitedCommand(quiet = false)) return false
        captureGuildUntilMs = System.currentTimeMillis() + 5_000L
        inGuildBlock = false
        setNotice(if (onlineOnly) "Loading online guild members..." else "Loading guild roster...")
        sendInternalCommand(if (onlineOnly) "guild online" else "guild list")
        return true
    }

    fun recordOutgoingDmTarget(username: String) {
        if (!VALID_USERNAME_REGEX.matches(username)) return
        lastSentDmTarget = username
        lastSentDmAtMs = System.currentTimeMillis()
        ensureDmTabOpen(username)
    }

    fun sendDirectMessage(username: String, text: String): Boolean {
        val clean = UNSAFE_CMD_CHARS.replace(text, "").trim().take(180)
        if (!VALID_USERNAME_REGEX.matches(username) || clean.isEmpty()) return false
        recordOutgoingDmTarget(username)
        sendInternalCommand("msg $username $clean")
        return true
    }

    fun sendGuildMessage(text: String): Boolean {
        val clean = UNSAFE_CMD_CHARS.replace(text, "").trim().take(180)
        if (clean.isEmpty()) return false
        sendInternalCommand("gc $clean")
        return true
    }

    fun sendPartyInvite(username: String) {
        if (!VALID_USERNAME_REGEX.matches(username)) return
        setNotice("Invited $username to party!")
        sendInternalCommand("p invite $username")
    }

    fun sendVisit(username: String) {
        if (!VALID_USERNAME_REGEX.matches(username)) return
        Minecraft.getInstance().gui.setScreen(null)
        sendInternalCommand("visit $username")
    }

    fun sendProfileView(username: String) {
        if (!VALID_USERNAME_REGEX.matches(username)) return
        Minecraft.getInstance().gui.setScreen(null)
        sendInternalCommand("pv $username")
    }

    fun sendRemoveFriend(username: String) {
        if (!VALID_USERNAME_REGEX.matches(username)) return
        friendsMap.remove(username.lowercase())
        setNotice("Removed $username from friends.")
        sendInternalCommand("f remove $username")
    }

    // ─── Favorites & Custom Groups API (Persisted in config/skydreams_social.json) ───
    fun isFavorite(username: String): Boolean = username.lowercase() in SocialProfile.data.favorites

    fun toggleFavorite(username: String): Boolean {
        val key = username.lowercase()
        val added = if (key in SocialProfile.data.favorites) {
            SocialProfile.data.favorites.remove(key)
            false
        } else {
            SocialProfile.data.favorites.add(key)
            val meta = SocialProfile.getOrCreateMeta(username)
            friendsMap[key]?.let { f ->
                meta.username = f.username
                meta.nameColor = f.nameColor
                if (f.rankTag.isNotBlank()) meta.rankTag = f.rankTag
                if (f.skyblockLevel > 0) meta.skyblockLevel = f.skyblockLevel
                if (f.lastSeenOnlineMs > 0L) meta.lastSeenOnlineMs = f.lastSeenOnlineMs
            }
            guildMap[key]?.let { g ->
                meta.username = g.username
                meta.nameColor = g.nameColor
                if (g.rankTag.isNotBlank()) meta.rankTag = g.rankTag
            }
            true
        }
        SocialProfile.save()
        setNotice(if (added) "★ Added $username to Favorites" else "Removed $username from Favorites")
        return added
    }

    fun groups(): List<SocialGroup> = SocialProfile.data.groups

    fun createGroup(rawName: String): SocialGroup? {
        val clean = rawName.trim().take(24)
        if (clean.isEmpty()) return null
        if (SocialProfile.data.groups.any { it.name.equals(clean, ignoreCase = true) }) {
            setNotice("Group '$clean' already exists!")
            return null
        }
        val group = SocialGroup(id = UUID.randomUUID().toString().take(8), name = clean)
        SocialProfile.data.groups.add(group)
        SocialProfile.save()
        setNotice("Created group '$clean'!")
        return group
    }

    fun deleteGroup(groupId: String) {
        val removed = SocialProfile.data.groups.firstOrNull { it.id == groupId }
        if (removed != null) {
            SocialProfile.data.groups.remove(removed)
            SocialProfile.save()
            setNotice("Deleted group '${removed.name}'.")
        }
    }

    fun isMemberInGroup(groupId: String, username: String): Boolean {
        val group = SocialProfile.data.groups.firstOrNull { it.id == groupId } ?: return false
        return username.lowercase() in group.members
    }

    fun toggleMemberInGroup(groupId: String, username: String): Boolean {
        val group = SocialProfile.data.groups.firstOrNull { it.id == groupId } ?: return false
        val key = username.lowercase()
        val added = if (key in group.members) {
            group.members.remove(key)
            false
        } else {
            group.members.add(key)
            SocialProfile.getOrCreateMeta(username)
            true
        }
        SocialProfile.save()
        setNotice(if (added) "Added $username to '${group.name}'" else "Removed $username from '${group.name}'")
        return added
    }

    fun groupOnlineCounts(group: SocialGroup): Pair<Int, Int> {
        var online = 0
        for (memberKey in group.members) {
            val f = friendsMap[memberKey]
            val g = guildMap[memberKey]
            val isOn = (f != null && f.presence != SocialPresence.OFFLINE) ||
                (g != null && g.presence != SocialPresence.OFFLINE)
            if (isOn) online++
        }
        return online to group.members.size
    }

    private fun canSendRateLimitedCommand(quiet: Boolean): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastCommandSentMs < 650L) {
            if (!quiet) setNotice("Wait a moment before refreshing again...")
            return false
        }
        lastCommandSentMs = now
        return true
    }

    private fun sendInternalCommand(command: String) {
        val safe = UNSAFE_CMD_CHARS.replace(command, "").trim().take(220)
        if (safe.isEmpty()) return
        val connection = Minecraft.getInstance().connection ?: return
        sendingInternalCommand = true
        try {
            connection.sendCommand(safe)
        } catch (e: Exception) {
            SkydreamsMod.logger.warn("Failed to send social command /{}: {}", safe, e.message)
        } finally {
            sendingInternalCommand = false
        }
    }

    private fun setNotice(msg: String) {
        statusNotice = msg
        statusNoticeUntilMs = System.currentTimeMillis() + 3_500L
    }

    private data class StyledSpan(val text: String, val colorRgb: Int?, val hoverText: String?)

    private fun extractStyledSpans(component: Component): List<StyledSpan> {
        val result = mutableListOf<StyledSpan>()
        var carryLegacyColor: Int? = null
        var lastStyleColor: Int? = null
        component.visit(
            { style: Style, rawText: String ->
                if (rawText.isNotEmpty()) {
                    val hoverComp = (style.hoverEvent as? HoverEvent.ShowText)?.value()
                    val hoverStr = hoverComp?.string?.let(::stripFormatting)
                    val styleCol = style.color?.value
                    if (styleCol != null && styleCol != lastStyleColor) {
                        // Explicit style color change on a child component overrides carried legacy color
                        carryLegacyColor = null
                    }
                    lastStyleColor = styleCol
                    val baseColor = carryLegacyColor ?: styleCol
                    // Split inline §x legacy color codes so Hypixel's §a/§b/§6/§7 rank colors are ALWAYS preserved!
                    var activeColor = baseColor
                    val buf = StringBuilder()
                    var i = 0
                    while (i < rawText.length) {
                        val ch = rawText[i]
                        if (ch == '§' && i + 1 < rawText.length) {
                            val code = rawText[i + 1].lowercaseChar()
                            if (buf.isNotEmpty()) {
                                result += StyledSpan(buf.toString(), activeColor, hoverStr)
                                buf.setLength(0)
                            }
                            if (code == 'r') {
                                activeColor = style.color?.value
                                carryLegacyColor = null
                            } else {
                                LEGACY_COLOR_RGB[code]?.let { rgb ->
                                    activeColor = rgb
                                    carryLegacyColor = rgb
                                }
                            }
                            i += 2
                        } else {
                            if (ch == '\n') {
                                carryLegacyColor = null
                            }
                            buf.append(ch)
                            i++
                        }
                    }
                    if (buf.isNotEmpty()) {
                        result += StyledSpan(buf.toString(), activeColor, hoverStr)
                    }
                }
                Optional.empty<Unit>()
            },
            Style.EMPTY,
        )
        return result
    }

    private fun inferRankFromColor(rgbWithAlpha: Int, existingRank: String): String {
        if (existingRank.isNotBlank()) return existingRank
        // Gold (§6 = 0xFFAA00) on Hypixel /fl is uniquely MVP++
        return if ((rgbWithAlpha and 0xFFFFFF) == 0xFFAA00) "[MVP++]" else ""
    }

    private fun extractLineSpans(spans: List<StyledSpan>): List<List<StyledSpan>> {
        val lines = mutableListOf<MutableList<StyledSpan>>(mutableListOf())
        for (span in spans) {
            val parts = span.text.split("\n")
            for (i in parts.indices) {
                if (i > 0) lines += mutableListOf<StyledSpan>()
                val part = parts[i]
                if (part.isNotEmpty()) {
                    lines.last() += StyledSpan(part, span.colorRgb, span.hoverText)
                }
            }
        }
        return lines
    }

    private fun findColorForToken(spans: List<StyledSpan>, token: String): Int? {
        for (span in spans) {
            if (span.text.contains(token, ignoreCase = true) && span.colorRgb != null) {
                return (0xFF shl 24) or (span.colorRgb and 0xFFFFFF)
            }
        }
        return null
    }

    private fun parseDurationWordsToMs(raw: String): Long {
        var totalSeconds = 0L
        for (m in DURATION_WORD_REGEX.findAll(raw)) {
            val rawNum = m.groupValues[1].lowercase()
            val amount = if (rawNum == "a" || rawNum == "an") 1L else (rawNum.toLongOrNull() ?: continue)
            val unit = m.groupValues[2].lowercase()
            totalSeconds += when {
                unit.startsWith("year") || unit == "yr" -> amount * 365L * 86_400L
                unit.startsWith("month") || unit == "mo" -> amount * 30L * 86_400L
                unit.startsWith("week") || unit == "wk" -> amount * 7L * 86_400L
                unit.startsWith("day") -> amount * 86_400L
                unit.startsWith("hour") || unit == "hr" -> amount * 3_600L
                unit.startsWith("min") -> amount * 60L
                unit.startsWith("sec") -> amount
                else -> 0L
            }
        }
        return totalSeconds * 1_000L
    }

    fun formatCompactDuration(raw: String): String {
        if (raw.isBlank()) return ""
        val parts = mutableListOf<String>()
        for (m in DURATION_WORD_REGEX.findAll(raw)) {
            val rawNum = m.groupValues[1].lowercase()
            val amount = if (rawNum == "a" || rawNum == "an") 1L else (rawNum.toLongOrNull() ?: continue)
            val unit = m.groupValues[2].lowercase()
            val suffix = when {
                unit.startsWith("year") || unit == "yr" -> "y"
                unit.startsWith("month") || unit == "mo" -> "mo"
                unit.startsWith("week") || unit == "wk" -> "w"
                unit.startsWith("day") -> "d"
                unit.startsWith("hour") || unit == "hr" -> "h"
                unit.startsWith("min") -> "m"
                unit.startsWith("sec") -> "s"
                else -> ""
            }
            if (suffix.isNotEmpty()) parts += "$amount$suffix"
        }
        return if (parts.isNotEmpty()) parts.take(2).joinToString(" ") else raw
    }

    fun formatOfflineAgo(lastSeenOnlineMs: Long): String {
        if (lastSeenOnlineMs <= 0L) return "Offline"
        val diffSec = ((System.currentTimeMillis() - lastSeenOnlineMs) / 1_000L).coerceAtLeast(0L)
        val years = diffSec / (365L * 86_400L)
        val months = (diffSec % (365L * 86_400L)) / (30L * 86_400L)
        val days = (diffSec % (30L * 86_400L)) / 86_400L
        val hours = (diffSec % 86_400L) / 3_600L
        val mins = (diffSec % 3_600L) / 60L
        val ago = when {
            years > 0 -> if (months > 0) "${years}y ${months}mo ago" else "${years}y ago"
            months > 0 -> if (days > 0) "${months}mo ${days}d ago" else "${months}mo ago"
            days > 0 -> if (hours > 0) "${days}d ${hours}h ago" else "${days}d ago"
            hours > 0 -> if (mins > 0) "${hours}h ${mins}m ago" else "${hours}h ago"
            mins > 0 -> "${mins}m ago"
            else -> "just now"
        }
        return "Offline — $ago"
    }

    private fun handleIncomingGameMessage(message: Component): Boolean {
        val now = System.currentTimeMillis()
        val rawFull = message.string
        val cleanFull = stripFormatting(rawFull)
        val lines = cleanFull.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return true

        val spans = extractStyledSpans(message)
        val lineSpanGroups = extractLineSpans(spans)

        // 0. Passive SkyBlock Level & Rank capture from public chat (never hides chat!)
        for (line in lines) {
            SB_CHAT_LEVEL_REGEX.find(line)?.let { m ->
                val lvl = m.groupValues[1].toIntOrNull() ?: -1
                val rankTag = m.groupValues[2].trim()
                val name = m.groupValues[3]
                if (lvl in 1..1000) {
                    recordPlayerMeta(
                        username = name,
                        rankTag = rankTag,
                        skyblockLevel = lvl,
                        nameColor = findColorForToken(spans, name),
                        seenOnlineNow = true,
                        now = now,
                    )
                }
            }
        }

        // 1. Live DM capture (never hidden from chat! Supports Hypixel Best Friend ☆ stars too!)
        for (line in lines) {
            DM_REGEX.matchEntire(line)?.let { m ->
                val direction = m.groupValues[1]
                val name = m.groupValues[2]
                val body = m.groupValues[3]
                val rankTag = ""
                val fromSelf = direction.equals("To", ignoreCase = true)
                val myName = Minecraft.getInstance().player?.gameProfile?.name.orEmpty()
                val mentionsMe = !fromSelf && matchesMention(body, myName)
                val key = name.lowercase()
                val nameCol = findColorForToken(spans, name) ?: 0xFF5CE1FF.toInt()
                val list = dmHistories.computeIfAbsent(key) { CopyOnWriteArrayList() }
                val msgObj = SocialChatMessage(
                    sender = if (fromSelf) "You" else name,
                    senderColor = if (fromSelf) 0xFF55FF7F.toInt() else nameCol,
                    content = body,
                    fromSelf = fromSelf,
                    timestamp = timeFormat.format(Date()),
                    rankTag = rankTag,
                    mentionsMe = mentionsMe,
                )
                list += msgObj
                while (list.size > 100) list.removeAt(0)
                persistDmMessage(key, msgObj)

                recordPlayerMeta(
                    username = name,
                    rankTag = rankTag,
                    nameColor = if (!fromSelf) nameCol else null,
                    seenOnlineNow = !fromSelf,
                    now = now,
                )

                if (!fromSelf) {
                    val existing = friendsMap[key]
                    if (existing != null) {
                        friendsMap[key] = existing.copy(
                            presence = if (existing.presence == SocialPresence.OFFLINE) SocialPresence.ONLINE else existing.presence,
                            location = if (existing.presence == SocialPresence.OFFLINE) "Online" else existing.location,
                            lastSeenOnlineMs = now,
                            lastUpdatedMs = now,
                        )
                    }
                    ensureDmTabOpen(name)
                    if (!isActivelyViewingDm(name)) {
                        unreadDmCounts[key] = (unreadDmCounts[key] ?: 0) + 1
                        lastUnreadDmSender = name
                        DmToastHud.push(
                            sender = name,
                            rankTag = "",
                            nameColor = nameCol,
                            message = body,
                            badgeLabel = if (mentionsMe) "DM @" else "DM",
                        )
                    }
                } else {
                    ensureDmTabOpen(name)
                }
                return true
            }
        }

        // 2. Live Friend joined / left (never hidden from chat!)
        for (line in lines) {
            FRIEND_JOIN_LEFT_REGEX.matchEntire(line)?.let { m ->
                val rankTag = m.groupValues[1].trim()
                val name = m.groupValues[2]
                val joined = m.groupValues[3].equals("joined", ignoreCase = true)
                val key = name.lowercase()
                val col = findColorForToken(spans, name) ?: friendsMap[key]?.nameColor ?: 0xFF5CE1FF.toInt()
                val meta = recordPlayerMeta(
                    username = name,
                    rankTag = rankTag,
                    nameColor = col,
                    seenOnlineNow = true, // Both join & leave mean they were online right now!
                    now = now,
                )
                val prev = friendsMap[key]
                friendsMap[key] = FriendEntry(
                    username = prev?.username ?: name,
                    rankTag = rankTag.ifBlank { prev?.rankTag.orEmpty().ifBlank { meta.rankTag } },
                    nameColor = col,
                    skyblockLevel = maxOf(prev?.skyblockLevel ?: -1, meta.skyblockLevel),
                    presence = if (joined) SocialPresence.ONLINE else SocialPresence.OFFLINE,
                    location = if (joined) "Online" else "Offline",
                    lastSeenOnlineMs = now,
                    friendsForText = prev?.friendsForText.orEmpty().ifBlank { meta.friendsForText },
                    pageIndex = prev?.pageIndex ?: 1,
                    lastUpdatedMs = now,
                )
                if (joined && isFavorite(name) && SkydreamsConfig.data.favoriteOnlineToastEnabled) {
                    val nick = nicknameFor(name)
                    val displayLabel = if (nick.isNotBlank()) "★ $nick ($name)" else "★ $name"
                    DmToastHud.push(
                        sender = name,
                        rankTag = displayLabel,
                        nameColor = 0xFFFFDF7A.toInt(),
                        message = "Logged into Hypixel",
                        badgeLabel = "ONLINE",
                        accentColor = 0xFFFFD155.toInt(),
                        jumpChannel = "DM",
                    )
                }
                return true
            }
        }

        // 3. Live Guild joined / left & Guild Chat (never hidden from chat!)
        for (line in lines) {
            GUILD_JOIN_LEFT_REGEX.matchEntire(line)?.let { m ->
                val rankTag = m.groupValues[1].trim()
                val name = m.groupValues[2]
                val joined = m.groupValues[3].equals("joined", ignoreCase = true)
                val key = name.lowercase()
                val prev = guildMap[key]
                val col = findColorForToken(spans, name) ?: prev?.nameColor ?: 0xFFD8E2F4.toInt()
                val meta = recordPlayerMeta(name, rankTag = rankTag, nameColor = col, seenOnlineNow = true, now = now)
                guildMap[key] = GuildMemberEntry(
                    username = prev?.username ?: name,
                    rankTag = rankTag.ifBlank { prev?.rankTag.orEmpty().ifBlank { meta.rankTag } },
                    guildRank = prev?.guildRank ?: "Member",
                    nameColor = col,
                    skyblockLevel = maxOf(prev?.skyblockLevel ?: -1, meta.skyblockLevel),
                    presence = if (joined) SocialPresence.ONLINE else SocialPresence.OFFLINE,
                    lastSeenOnlineMs = now,
                    lastUpdatedMs = now,
                )
                return true
            }

            GUILD_CHAT_REGEX.matchEntire(line)?.let { m ->
                val rankTag = m.groupValues[1].trim()
                val name = m.groupValues[2]
                val body = m.groupValues[3]
                if (!body.equals("joined.", ignoreCase = true) && !body.equals("left.", ignoreCase = true)) {
                    val myName = Minecraft.getInstance().player?.gameProfile?.name.orEmpty()
                    val fromSelf = myName.isNotBlank() && name.equals(myName, ignoreCase = true)
                    val col = findColorForToken(spans, name) ?: 0xFF55FF7F.toInt()
                    val mentionsMe = !fromSelf && matchesMention(body, myName)
                    recordPlayerMeta(name, rankTag = rankTag, nameColor = col, seenOnlineNow = true, now = now)
                    guildChatHistory += SocialChatMessage(
                        sender = name,
                        senderColor = col,
                        content = body,
                        fromSelf = fromSelf,
                        timestamp = timeFormat.format(Date()),
                        rankTag = rankTag,
                        mentionsMe = mentionsMe,
                    )
                    while (guildChatHistory.size > 150) guildChatHistory.removeAt(0)
                    if (!fromSelf) {
                        unreadGuildCount++
                        if (mentionsMe && !isActivelyViewingGuild() && SkydreamsConfig.data.mentionGuildEnabled) {
                            unreadGuildMentions++
                            latestGuildMentionText = body
                            latestMentionChannel = "GUILD"
                            DmToastHud.push(
                                sender = name,
                                rankTag = rankTag,
                                nameColor = col,
                                message = body,
                                badgeLabel = "GUILD @",
                                accentColor = 0xFFFFD155.toInt(),
                                jumpChannel = "GUILD",
                            )
                        }
                    }
                    return true
                }
            }
        }

        // 3b. Live Party, Officer & Co-op Chat @mention / custom trigger word alerts (never hidden from chat!)
        val myName = Minecraft.getInstance().player?.gameProfile?.name.orEmpty()
        for (line in lines) {
            PARTY_CHAT_REGEX.matchEntire(line)?.let { m ->
                val rankTag = m.groupValues[1].trim()
                val name = m.groupValues[2]
                val body = m.groupValues[3]
                val fromSelf = myName.isNotBlank() && name.equals(myName, ignoreCase = true)
                if (!fromSelf && SkydreamsConfig.data.mentionPartyEnabled && matchesMention(body, myName)) {
                    unreadPartyMentions++
                    latestPartyMentionText = body
                    latestMentionChannel = "PARTY"
                    val col = findColorForToken(spans, name) ?: 0xFF5CE1FF.toInt()
                    DmToastHud.push(
                        sender = name,
                        rankTag = rankTag,
                        nameColor = col,
                        message = body,
                        badgeLabel = "PARTY @",
                        accentColor = 0xFF5CE1FF.toInt(),
                        jumpChannel = "PARTY",
                    )
                }
                return true
            }
            OFFICER_CHAT_REGEX.matchEntire(line)?.let { m ->
                val rankTag = m.groupValues[1].trim()
                val name = m.groupValues[2]
                val body = m.groupValues[3]
                val fromSelf = myName.isNotBlank() && name.equals(myName, ignoreCase = true)
                if (!fromSelf && SkydreamsConfig.data.mentionGuildEnabled && matchesMention(body, myName)) {
                    unreadGuildMentions++
                    latestGuildMentionText = body
                    latestMentionChannel = "GUILD"
                    val col = findColorForToken(spans, name) ?: 0xFFFFD155.toInt()
                    DmToastHud.push(
                        sender = name,
                        rankTag = rankTag,
                        nameColor = col,
                        message = body,
                        badgeLabel = "GUILD @",
                        accentColor = 0xFFFFD155.toInt(),
                        jumpChannel = "GUILD",
                    )
                }
                return true
            }
            COOP_CHAT_REGEX.matchEntire(line)?.let { m ->
                val rankTag = m.groupValues[1].trim()
                val name = m.groupValues[2]
                val body = m.groupValues[3]
                val fromSelf = myName.isNotBlank() && name.equals(myName, ignoreCase = true)
                if (!fromSelf && SkydreamsConfig.data.mentionAllChatEnabled && matchesMention(body, myName)) {
                    unreadAllMentions++
                    latestAllMentionText = body
                    latestMentionChannel = "ALL"
                    val col = findColorForToken(spans, name) ?: 0xFF5CE1FF.toInt()
                    DmToastHud.push(
                        sender = name,
                        rankTag = rankTag,
                        nameColor = col,
                        message = body,
                        badgeLabel = "CHAT @",
                        accentColor = 0xFFC882FF.toInt(),
                        jumpChannel = "ALL",
                    )
                }
                return true
            }
        }

        // 3c. Live Hypixel DM rejection notice (e.g. "That player is not online!") shown directly inside the DM feed!
        val recentDmTarget = lastSentDmTarget
        if (!recentDmTarget.isNullOrBlank() && (now - lastSentDmAtMs) <= 4_500L) {
            for (line in lines) {
                val lowerLine = line.lowercase()
                if (DM_ERROR_PHRASES.any { it in lowerLine }) {
                    val key = recentDmTarget.lowercase()
                    val list = dmHistories.computeIfAbsent(key) { CopyOnWriteArrayList() }
                    list += SocialChatMessage(
                        sender = "Notice",
                        senderColor = 0xFFFF5F5F.toInt(),
                        content = line,
                        fromSelf = false,
                        timestamp = timeFormat.format(Date()),
                        isSystemNotice = true,
                    )
                    while (list.size > 100) list.removeAt(0)
                    if ("not online" in lowerLine) {
                        friendsMap[key]?.let { prev ->
                            friendsMap[key] = prev.copy(
                                presence = SocialPresence.OFFLINE,
                                location = "Offline",
                                lastUpdatedMs = now,
                            )
                        }
                    }
                    lastSentDmAtMs = 0L
                    return true
                }
            }
        }

        // 3d. All/Public Chat @mention & trigger word alerts (NOT gated by stale inFriendsBlock/inGuildBlock!)
        if (SkydreamsConfig.data.mentionAllChatEnabled && !cleanFull.contains("●")) {
            for (line in lines) {
                if (line.startsWith("Guild >", ignoreCase = true) ||
                    line.startsWith("Party >", ignoreCase = true) ||
                    line.startsWith("Officer >", ignoreCase = true) ||
                    line.startsWith("Co-op >", ignoreCase = true) ||
                    line.startsWith("Friend >", ignoreCase = true) ||
                    line.startsWith("From ", ignoreCase = true) ||
                    line.startsWith("To ", ignoreCase = true) ||
                    FRIENDS_HEADER_REGEX.containsMatchIn(line) ||
                    FRIEND_ONLINE_REGEX.matches(line) ||
                    FRIEND_OFFLINE_REGEX.matches(line) ||
                    GUILD_NAME_REGEX.matches(line) ||
                    GUILD_TOTAL_REGEX.matches(line) ||
                    GUILD_ONLINE_REGEX.matches(line) ||
                    GUILD_OFFLINE_REGEX.matches(line)
                ) {
                    continue
                }
                ALL_CHAT_REGEX.matchEntire(line)?.let { m ->
                    val name = m.groupValues[1]
                    val body = m.groupValues[2]
                    val prefixBeforeName = line.substringBefore(name)
                    val tags = BRACKET_TAG_REGEX.findAll(prefixBeforeName).map { it.value.uppercase() }.toList()
                    if (tags.any { it in IGNORED_CHAT_TAGS }) return@let
                    if (name.lowercase() in IGNORED_CHAT_SENDERS) return@let
                    val fromSelf = myName.isNotBlank() && name.equals(myName, ignoreCase = true)
                    if (!fromSelf && matchesMention(body, myName)) {
                        unreadAllMentions++
                        latestAllMentionText = body
                        latestMentionChannel = "ALL"
                        val col = findColorForToken(spans, name) ?: 0xFFD49BFF.toInt()
                        DmToastHud.push(
                            sender = name,
                            rankTag = "",
                            nameColor = col,
                            message = body,
                            badgeLabel = "CHAT @",
                            accentColor = 0xFFC882FF.toInt(),
                            jumpChannel = "ALL",
                        )
                    }
                }
            }
        }

        // 4. Parse Friends List (/fl) INCLUDING Hypixel's HoverEvent ("Last seen X ago" & "Friends for Y")!
        var matchedFriendsLine = false
        var profileDirty = false
        for (lineSpans in lineSpanGroups) {
            val line = lineSpans.joinToString("") { it.text }.trim()
            if (line.isEmpty()) continue

            FRIENDS_HEADER_REGEX.find(line)?.let { m ->
                val page = m.groupValues[1].toIntOrNull() ?: 1
                val total = m.groupValues[2].toIntOrNull() ?: 1
                friendsCurrentPage = page
                friendsTotalPages = total
                loadedFriendPages.add(page)
                friendsLoaded = true
                inFriendsBlock = true
                matchedFriendsLine = true
            }

            // Collect any hover tooltip text attached to this friend's line!
            val lineHovers = lineSpans.mapNotNull { it.hoverText }.distinct().joinToString("\n")
            val parsedLastSeenOffsetMs = LAST_SEEN_REGEX.find(lineHovers)?.let { m ->
                parseDurationWordsToMs(m.groupValues[1])
            } ?: -1L
            val parsedFriendsFor = FRIENDS_FOR_REGEX.find(lineHovers)?.groupValues?.get(1)?.trim().orEmpty()

            FRIEND_ONLINE_REGEX.matchEntire(line)?.let { m ->
                val rankTag = m.groupValues[1].trim()
                val name = m.groupValues[2]
                val loc = m.groupValues[3].trim()
                val isAway = loc.contains("Limbo", ignoreCase = true) || loc.contains("AFK", ignoreCase = true)
                val col = findColorForToken(lineSpans, name) ?: 0xFFAAAAAA.toInt()
                val key = name.lowercase()
                val guildRank = guildMap[key]?.rankTag.orEmpty()
                val meta = SocialProfile.getOrCreateMeta(name)
                meta.username = name
                meta.nameColor = col
                meta.lastSeenOnlineMs = now
                if (rankTag.isNotBlank()) meta.rankTag = rankTag
                else if (guildRank.isNotBlank() && meta.rankTag.isBlank()) meta.rankTag = guildRank
                else meta.rankTag = inferRankFromColor(col, meta.rankTag)
                if (parsedFriendsFor.isNotBlank()) meta.friendsForText = formatCompactDuration(parsedFriendsFor)
                profileDirty = true

                friendsMap[key] = FriendEntry(
                    username = name,
                    rankTag = meta.rankTag,
                    nameColor = col,
                    skyblockLevel = meta.skyblockLevel,
                    presence = if (isAway) SocialPresence.AWAY else SocialPresence.ONLINE,
                    location = loc,
                    lastSeenOnlineMs = now,
                    friendsForText = meta.friendsForText,
                    pageIndex = friendsCurrentPage.coerceAtLeast(1),
                    lastUpdatedMs = now,
                )
                friendsLoaded = true
                matchedFriendsLine = true
            }

            FRIEND_OFFLINE_REGEX.matchEntire(line)?.let { m ->
                val rankTag = m.groupValues[1].trim()
                val name = m.groupValues[2]
                val col = findColorForToken(lineSpans, name) ?: 0xFFAAAAAA.toInt()
                val key = name.lowercase()
                val guildRank = guildMap[key]?.rankTag.orEmpty()
                val meta = SocialProfile.getOrCreateMeta(name)
                meta.username = name
                meta.nameColor = col
                if (rankTag.isNotBlank()) meta.rankTag = rankTag
                else if (guildRank.isNotBlank() && meta.rankTag.isBlank()) meta.rankTag = guildRank
                else meta.rankTag = inferRankFromColor(col, meta.rankTag)
                if (parsedLastSeenOffsetMs >= 0L) {
                    meta.lastSeenOnlineMs = (now - parsedLastSeenOffsetMs).coerceAtLeast(1L)
                }
                if (parsedFriendsFor.isNotBlank()) meta.friendsForText = formatCompactDuration(parsedFriendsFor)
                profileDirty = true

                friendsMap[key] = FriendEntry(
                    username = name,
                    rankTag = meta.rankTag,
                    nameColor = col,
                    skyblockLevel = meta.skyblockLevel,
                    presence = SocialPresence.OFFLINE,
                    location = "Offline",
                    lastSeenOnlineMs = meta.lastSeenOnlineMs,
                    friendsForText = meta.friendsForText,
                    pageIndex = friendsCurrentPage.coerceAtLeast(1),
                    lastUpdatedMs = now,
                )
                friendsLoaded = true
                matchedFriendsLine = true
            }
        }

        if (profileDirty) SocialProfile.save()

        if (matchedFriendsLine) {
            setNotice("Loaded Friends page $friendsCurrentPage/$friendsTotalPages (${onlineFriendCount()} online)")
            if (now <= captureFriendsUntilMs) return false
            return true
        }

        // 5. Parse Guild List / Guild Online (/g list, /g online)
        var matchedGuildLine = false
        for (line in lines) {
            GUILD_NAME_REGEX.matchEntire(line)?.let { m ->
                guildName = m.groupValues[1].trim()
                guildMap.clear()
                guildRankOrder.clear()
                currentGuildRankHeader = "Member"
                guildLoaded = true
                inGuildBlock = true
                matchedGuildLine = true
            }

            GUILD_RANK_HEADER_REGEX.matchEntire(line)?.let { m ->
                val rank = m.groupValues[1].trim()
                if (rank.isNotEmpty()) {
                    currentGuildRankHeader = rank
                    if (rank !in guildRankOrder) guildRankOrder += rank
                    inGuildBlock = true
                    matchedGuildLine = true
                }
            }

            GUILD_TOTAL_REGEX.matchEntire(line)?.let { m ->
                guildTotalReported = m.groupValues[1].toIntOrNull() ?: guildTotalReported
                matchedGuildLine = true
            }
            GUILD_ONLINE_REGEX.matchEntire(line)?.let { m ->
                guildOnlineReported = m.groupValues[1].toIntOrNull() ?: guildOnlineReported
                matchedGuildLine = true
            }
            GUILD_OFFLINE_REGEX.matchEntire(line)?.let {
                matchedGuildLine = true
            }
        }

        if (cleanFull.contains("●")) {
            val parsedCount = parseGuildRosterSpans(spans, now)
            if (parsedCount > 0) {
                guildLoaded = true
                matchedGuildLine = true
                SocialProfile.save()
            }
        }

        if (matchedGuildLine) {
            setNotice("Loaded Guild ($guildName — ${onlineGuildCount()} online)")
            if (now <= captureGuildUntilMs) return false
            return true
        }

        if (lines.all { DIVIDER_REGEX.matches(it) }) {
            if (now <= captureFriendsUntilMs && (inFriendsBlock || !friendsLoaded)) return false
            if (now <= captureGuildUntilMs && (inGuildBlock || !guildLoaded)) return false
        }

        return true
    }

    private fun recordPlayerMeta(
        username: String,
        rankTag: String = "",
        skyblockLevel: Int = -1,
        nameColor: Int? = null,
        seenOnlineNow: Boolean = false,
        now: Long = System.currentTimeMillis(),
    ): CachedPlayerMeta {
        val key = username.lowercase()
        val isTracked = friendsMap.containsKey(key) || guildMap.containsKey(key) || key in SocialProfile.data.players ||
            key in SocialProfile.data.favorites
        if (!isTracked) {
            return CachedPlayerMeta(
                username = username,
                rankTag = rankTag,
                nameColor = nameColor ?: 0xFF5CE1FF.toInt(),
                skyblockLevel = skyblockLevel,
                lastSeenOnlineMs = if (seenOnlineNow) now else 0L,
            )
        }
        val meta = SocialProfile.getOrCreateMeta(username)
        var changed = false
        if (rankTag.isNotBlank() && meta.rankTag != rankTag) {
            meta.rankTag = rankTag
            changed = true
        }
        if (skyblockLevel > 0 && meta.skyblockLevel != skyblockLevel) {
            meta.skyblockLevel = skyblockLevel
            changed = true
        }
        if (nameColor != null && meta.nameColor != nameColor) {
            meta.nameColor = nameColor
            changed = true
        }
        if (seenOnlineNow && now - meta.lastSeenOnlineMs > 30_000L) {
            meta.lastSeenOnlineMs = now
            changed = true
        }

        friendsMap[key]?.let { f ->
            friendsMap[key] = f.copy(
                rankTag = meta.rankTag.ifBlank { f.rankTag },
                skyblockLevel = maxOf(f.skyblockLevel, meta.skyblockLevel),
                lastSeenOnlineMs = maxOf(f.lastSeenOnlineMs, meta.lastSeenOnlineMs),
            )
        }
        guildMap[key]?.let { g ->
            guildMap[key] = g.copy(
                rankTag = meta.rankTag.ifBlank { g.rankTag },
                skyblockLevel = maxOf(g.skyblockLevel, meta.skyblockLevel),
                lastSeenOnlineMs = maxOf(g.lastSeenOnlineMs, meta.lastSeenOnlineMs),
            )
        }

        if (changed) SocialProfile.save()
        return meta
    }

    private fun parseGuildRosterSpans(spans: List<StyledSpan>, now: Long): Int {
        var added = 0
        val currentText = StringBuilder()
        var lastTokenColor: Int? = null

        fun flushEntry(bulletColorRgb: Int?) {
            val raw = currentText.toString().trim()
            currentText.setLength(0)
            if (raw.isEmpty()) return
            if (raw.startsWith("--") || raw.contains("Guild Name:", ignoreCase = true) ||
                raw.contains("Members:", ignoreCase = true)
            ) return

            val rankMatch = Regex("^(\\[[^\\]]+\\])\\s*(.+)$").matchEntire(raw)
            val rankTag = rankMatch?.groupValues?.get(1).orEmpty()
            val name = (rankMatch?.groupValues?.get(2) ?: raw).trim()
            if (!Regex("^[A-Za-z0-9_]{1,16}$").matches(name)) return

            val isOnline = if (bulletColorRgb != null) {
                val r = (bulletColorRgb shr 16) and 0xFF
                val g = (bulletColorRgb shr 8) and 0xFF
                g > r
            } else {
                true
            }

            val col = lastTokenColor?.let { (0xFF shl 24) or (it and 0xFFFFFF) } ?: 0xFFD8E2F4.toInt()
            val key = name.lowercase()
            val meta = SocialProfile.getOrCreateMeta(name)
            meta.username = name
            meta.nameColor = col
            if (rankTag.isNotBlank()) meta.rankTag = rankTag
            if (isOnline) meta.lastSeenOnlineMs = now

            guildMap[key] = GuildMemberEntry(
                username = name,
                rankTag = meta.rankTag,
                guildRank = currentGuildRankHeader,
                nameColor = col,
                skyblockLevel = meta.skyblockLevel,
                presence = if (isOnline) SocialPresence.ONLINE else SocialPresence.OFFLINE,
                lastSeenOnlineMs = meta.lastSeenOnlineMs,
                lastUpdatedMs = now,
            )

            // Cross-enrich friend entry with exact [RANK] tag from Guild!
            friendsMap[key]?.let { f ->
                if (rankTag.isNotBlank() && f.rankTag.isBlank()) {
                    friendsMap[key] = f.copy(rankTag = rankTag)
                }
            }
            added++
        }

        for (span in spans) {
            val parts = span.text.split("\n")
            for (pIdx in parts.indices) {
                val piece = parts[pIdx]
                if (pIdx > 0) currentText.setLength(0)
                val sub = piece.split("●")
                for (i in sub.indices) {
                    val seg = sub[i]
                    if (seg.isNotBlank()) {
                        currentText.append(seg)
                        if (span.colorRgb != null && !seg.trim().startsWith("[")) {
                            lastTokenColor = span.colorRgb
                        }
                    }
                    if (i < sub.size - 1) flushEntry(span.colorRgb)
                }
            }
        }
        return added
    }

    fun sortedFriends(
        query: String,
        onlineOnly: Boolean,
        sortMode: SocialSortMode = SocialSortMode.STATUS,
        onlyFavorites: Boolean = false,
        filterMemberKeys: Set<String>? = null,
    ): List<FriendEntry> {
        val q = query.trim()

        // Build unified list if viewing Favorites or a Group (can include guildmates too!)
        val source: Collection<FriendEntry> = if (onlyFavorites || filterMemberKeys != null) {
            val keys = when {
                filterMemberKeys != null -> filterMemberKeys
                else -> SocialProfile.data.favorites
            }
            keys.mapNotNull { key ->
                friendsMap[key]
                    ?: guildMap[key]?.let { g ->
                        FriendEntry(
                            username = g.username,
                            rankTag = g.rankTag,
                            nameColor = g.nameColor,
                            skyblockLevel = g.skyblockLevel,
                            presence = g.presence,
                            location = if (g.presence == SocialPresence.ONLINE) "Online (Guild)" else "Offline",
                            lastSeenOnlineMs = g.lastSeenOnlineMs,
                        )
                    }
                    ?: SocialProfile.data.players[key]?.takeIf { it.username.isNotBlank() }?.let { m ->
                        FriendEntry(
                            username = m.username,
                            rankTag = m.rankTag,
                            nameColor = m.nameColor,
                            skyblockLevel = m.skyblockLevel,
                            presence = SocialPresence.OFFLINE,
                            location = "Offline",
                            lastSeenOnlineMs = m.lastSeenOnlineMs,
                            friendsForText = m.friendsForText,
                        )
                    }
            }
        } else {
            friendsMap.values
        }

        val filtered = source.filter { f ->
            (!onlineOnly || f.presence != SocialPresence.OFFLINE) &&
                (q.isEmpty() ||
                    f.username.contains(q, ignoreCase = true) ||
                    f.location.contains(q, ignoreCase = true) ||
                    nicknameFor(f.username).contains(q, ignoreCase = true) ||
                    noteFor(f.username).contains(q, ignoreCase = true))
        }

        return when (sortMode) {
            SocialSortMode.STATUS -> filtered.sortedWith(
                compareBy<FriendEntry> { it.presence.sortRank }
                    .thenByDescending { if (isFavorite(it.username)) 1 else 0 }
                    .thenByDescending { unreadDmCounts[it.username.lowercase()] ?: 0 }
                    .thenBy { it.username.lowercase() },
            )
            SocialSortMode.ALPHABETICAL -> filtered.sortedBy { it.username.lowercase() }
            SocialSortMode.OFFLINE_RECENT -> filtered.sortedWith(
                // Online first, then most recently offline (largest lastSeenOnlineMs = smallest offline time!)
                compareBy<FriendEntry> { if (it.presence != SocialPresence.OFFLINE) 0 else 1 }
                    .thenByDescending { if (it.lastSeenOnlineMs > 0L) it.lastSeenOnlineMs else Long.MIN_VALUE }
                    .thenBy { it.username.lowercase() },
            )
            SocialSortMode.OFFLINE_OLDEST -> filtered.sortedWith(
                // Longest offline first (smallest known lastSeenOnlineMs first), then unknown, then online last
                compareBy<FriendEntry> {
                    when {
                        it.presence != SocialPresence.OFFLINE -> 2
                        it.lastSeenOnlineMs > 0L -> 0
                        else -> 1
                    }
                }
                    .thenBy { it.lastSeenOnlineMs }
                    .thenBy { it.username.lowercase() },
            )
        }
    }

    fun sortedGuildMembers(
        query: String,
        onlineOnly: Boolean,
        sortMode: SocialSortMode = SocialSortMode.STATUS,
    ): List<GuildMemberEntry> {
        val q = query.trim()
        val filtered = guildMap.values.filter { m ->
            (!onlineOnly || m.presence != SocialPresence.OFFLINE) &&
                (q.isEmpty() ||
                    m.username.contains(q, ignoreCase = true) ||
                    m.guildRank.contains(q, ignoreCase = true) ||
                    nicknameFor(m.username).contains(q, ignoreCase = true) ||
                    noteFor(m.username).contains(q, ignoreCase = true))
        }
        return when (sortMode) {
            SocialSortMode.ALPHABETICAL -> filtered.sortedBy { it.username.lowercase() }
            SocialSortMode.OFFLINE_RECENT -> filtered.sortedWith(
                compareBy<GuildMemberEntry> { if (it.presence != SocialPresence.OFFLINE) 0 else 1 }
                    .thenByDescending { it.lastSeenOnlineMs }
                    .thenBy { it.username.lowercase() },
            )
            SocialSortMode.OFFLINE_OLDEST -> filtered.sortedWith(
                compareBy<GuildMemberEntry> { if (it.presence != SocialPresence.OFFLINE) 2 else if (it.lastSeenOnlineMs > 0L) 0 else 1 }
                    .thenBy { it.lastSeenOnlineMs }
                    .thenBy { it.username.lowercase() },
            )
            SocialSortMode.STATUS -> filtered.sortedWith(
                compareBy<GuildMemberEntry> { it.presence.sortRank }
                    .thenBy { guildRankOrder.indexOf(it.guildRank).let { idx -> if (idx < 0) 999 else idx } }
                    .thenBy { it.username.lowercase() },
            )
        }
    }

    fun findPlayer(username: String): FriendEntry? {
        val key = username.lowercase()
        friendsMap[key]?.let { return it }
        guildMap[key]?.let { g ->
            return FriendEntry(
                username = g.username,
                rankTag = g.rankTag,
                nameColor = g.nameColor,
                skyblockLevel = g.skyblockLevel,
                presence = g.presence,
                location = if (g.presence == SocialPresence.ONLINE) "Online (Guild)" else "Offline",
                lastSeenOnlineMs = g.lastSeenOnlineMs,
            )
        }
        return SocialProfile.data.players[key]?.takeIf { it.username.isNotBlank() }?.let { m ->
            FriendEntry(
                username = m.username,
                rankTag = m.rankTag,
                nameColor = m.nameColor,
                skyblockLevel = m.skyblockLevel,
                presence = SocialPresence.OFFLINE,
                location = "Offline",
                lastSeenOnlineMs = m.lastSeenOnlineMs,
                friendsForText = m.friendsForText,
            )
        }
    }

    fun nextUnloadedFriendsPage(): Int? {
        if (friendsTotalPages <= 1) return null
        for (p in 1..friendsTotalPages) {
            if (p !in loadedFriendPages) return p
        }
        return null
    }

    fun onlineFriendCount(): Int = friendsMap.values.count { it.presence != SocialPresence.OFFLINE }
    fun favoriteCount(): Int = SocialProfile.data.favorites.size
    fun onlineFavoriteCount(): Int = SocialProfile.data.favorites.count { key ->
        val f = friendsMap[key]
        val g = guildMap[key]
        (f != null && f.presence != SocialPresence.OFFLINE) || (g != null && g.presence != SocialPresence.OFFLINE)
    }

    fun onlineGuildCount(): Int {
        val counted = guildMap.values.count { it.presence != SocialPresence.OFFLINE }
        return if (counted > 0 || guildLoaded) counted else guildOnlineReported.coerceAtLeast(0)
    }

    fun dmHistoryFor(username: String): List<SocialChatMessage> =
        dmHistories[username.lowercase()] ?: emptyList()

    fun clearAllDmHistory() {
        dmHistories.clear()
        unreadDmCounts.clear()
        SocialProfile.clearDmHistory()
        setNotice("Cleared saved DM history.")
    }

    private fun persistDmMessage(key: String, msg: SocialChatMessage) {
        val thread = SocialProfile.dmHistory.threads.computeIfAbsent(key) { mutableListOf() }
        thread += SavedChatMessage(
            sender = msg.sender,
            senderColor = msg.senderColor,
            content = msg.content,
            fromSelf = msg.fromSelf,
            timestamp = msg.timestamp,
            rankTag = msg.rankTag,
        )
        while (thread.size > 100) thread.removeAt(0)
        SocialProfile.saveDmHistory()
    }

    fun guildMessages(): List<SocialChatMessage> = guildChatHistory

    fun unreadDmCount(username: String): Int = unreadDmCounts[username.lowercase()] ?: 0

    fun totalUnreadDms(): Int = unreadDmCounts.values.sum()

    fun totalUnreadFavorites(): Int = SocialProfile.data.favorites.sumOf { key -> unreadDmCounts[key] ?: 0 }

    fun totalUnreadAlerts(): Int = totalUnreadDms() + unreadGuildMentions + unreadPartyMentions + unreadAllMentions

    fun clearGuildMentions() {
        unreadGuildMentions = 0
        unreadGuildCount = 0
    }

    fun openDmTabs(): List<String> = openDmTabsList

    fun ensureDmTabOpen(username: String) {
        val clean = username.trim()
        if (clean.isEmpty()) return
        if (openDmTabsList.none { it.equals(clean, ignoreCase = true) }) {
            openDmTabsList += clean
            while (openDmTabsList.size > 6) {
                openDmTabsList.removeAt(0)
            }
            SocialProfile.data.openDmTabs.clear()
            SocialProfile.data.openDmTabs.addAll(openDmTabsList)
            SocialProfile.save()
        }
    }

    fun closeDmTab(username: String): String? {
        val idx = openDmTabsList.indexOfFirst { it.equals(username, ignoreCase = true) }
        if (idx >= 0) {
            openDmTabsList.removeAt(idx)
            SocialProfile.data.openDmTabs.clear()
            SocialProfile.data.openDmTabs.addAll(openDmTabsList)
            SocialProfile.save()
        }
        return openDmTabsList.getOrNull(idx.coerceAtMost(openDmTabsList.lastIndex))
            ?: openDmTabsList.lastOrNull()
    }

    fun markDmRead(username: String) {
        val key = username.lowercase()
        unreadDmCounts.remove(key)
        if (lastUnreadDmSender?.equals(username, ignoreCase = true) == true) {
            lastUnreadDmSender = unreadDmCounts.entries.firstOrNull { it.value > 0 }?.key?.let { k -> findPlayer(k)?.username ?: k }
        }
        ensureDmTabOpen(username)
        activeDmTarget = username
    }

    fun nicknameFor(username: String): String =
        SocialProfile.data.players[username.lowercase()]?.nickname.orEmpty()

    fun setNickname(username: String, rawNickname: String) {
        val clean = rawNickname.trim().take(20)
        val meta = SocialProfile.getOrCreateMeta(username)
        if (meta.username.isBlank()) meta.username = username
        meta.nickname = clean
        SocialProfile.save()
        setNotice(if (clean.isNotEmpty()) "Set nickname for $username" else "Cleared nickname for $username")
    }

    fun noteFor(username: String): String =
        SocialProfile.data.players[username.lowercase()]?.note.orEmpty()

    fun setNote(username: String, rawNote: String) {
        val clean = rawNote.trim().take(80)
        val meta = SocialProfile.getOrCreateMeta(username)
        if (meta.username.isBlank()) meta.username = username
        meta.note = clean
        SocialProfile.save()
        setNotice(if (clean.isNotEmpty()) "Saved note for $username" else "Cleared note for $username")
    }

    fun matchesMentionForCurrentPlayer(text: String): Boolean {
        val myName = Minecraft.getInstance().player?.gameProfile?.name.orEmpty()
        return matchesMention(text, myName)
    }

    /**
     * Parses a verified player chat line into (senderName, messageBody), or null for system/drop/Diana/Sea Creature messages!
     */
    fun extractPlayerChatLine(cleanLine: String): Pair<String, String>? {
        val line = cleanLine.trim()
        if (line.isEmpty() || line.contains("●")) return null
        DM_REGEX.matchEntire(line)?.let { m ->
            val direction = m.groupValues[1]
            val name = m.groupValues[2]
            val body = m.groupValues[3]
            return (if (direction.equals("To", ignoreCase = true)) "__SELF__" else name) to body
        }
        GUILD_CHAT_REGEX.matchEntire(line)?.let { m ->
            val name = m.groupValues[2]
            val body = m.groupValues[3]
            if (!body.equals("joined.", ignoreCase = true) && !body.equals("left.", ignoreCase = true)) {
                return name to body
            }
            return null
        }
        OFFICER_CHAT_REGEX.matchEntire(line)?.let { m ->
            return m.groupValues[2] to m.groupValues[3]
        }
        PARTY_CHAT_REGEX.matchEntire(line)?.let { m ->
            return m.groupValues[2] to m.groupValues[3]
        }
        COOP_CHAT_REGEX.matchEntire(line)?.let { m ->
            return m.groupValues[2] to m.groupValues[3]
        }
        if (FRIENDS_HEADER_REGEX.containsMatchIn(line) ||
            FRIEND_ONLINE_REGEX.matches(line) ||
            FRIEND_OFFLINE_REGEX.matches(line) ||
            GUILD_NAME_REGEX.matches(line) ||
            GUILD_TOTAL_REGEX.matches(line) ||
            GUILD_ONLINE_REGEX.matches(line) ||
            GUILD_OFFLINE_REGEX.matches(line) ||
            line.startsWith("Friend >", ignoreCase = true)
        ) {
            return null
        }
        ALL_CHAT_REGEX.matchEntire(line)?.let { m ->
            val name = m.groupValues[1]
            val body = m.groupValues[2]
            val prefixBeforeName = line.substringBefore(name)
            val tags = BRACKET_TAG_REGEX.findAll(prefixBeforeName).map { it.value.uppercase() }.toList()
            if (tags.any { it in IGNORED_CHAT_TAGS }) return null
            if (name.lowercase() in IGNORED_CHAT_SENDERS) return null
            return name to body
        }
        return null
    }

    private fun matchesMention(text: String, myName: String): Boolean {
        if (myName.isNotBlank() && containsMention(text, myName)) return true
        val rawCustom = SkydreamsConfig.data.customMentionWords
        if (rawCustom.isBlank()) return false
        for (token in rawCustom.split(',', ';')) {
            val word = token.trim()
            if (word.length >= 2 && containsMention(text, word)) return true
        }
        return false
    }

    private fun containsMention(text: String, keyword: String): Boolean {
        val escaped = Regex.escape(keyword)
        return Regex("(?i)(?:^|[^A-Za-z0-9_])@?$escaped(?:$|[^A-Za-z0-9_])").containsMatchIn(text)
    }

    fun latestUnreadSenderOrNull(): String? {
        val cand = lastUnreadDmSender
        if (!cand.isNullOrBlank() && unreadDmCount(cand) > 0) return cand
        val firstKey = unreadDmCounts.entries.firstOrNull { it.value > 0 }?.key ?: return null
        return findPlayer(firstKey)?.username ?: firstKey
    }

    fun playerHead(username: String): ItemStack {
        val key = username.lowercase()
        return playerHeadCache.computeIfAbsent(key) {
            val stack = ItemStack(Items.PLAYER_HEAD)
            stack.set(DataComponents.PROFILE, ResolvableProfile.createUnresolved(username))
            stack
        }
    }

    private fun stripFormatting(input: String): String = FORMATTING_REGEX.replace(input, "")
}
