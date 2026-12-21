package com.skydreams.social

import com.skydreams.command.SkydreamsCommand
import com.skydreams.config.SkydreamsConfig
import com.skydreams.mixin.ChatComponentAccessor
import com.skydreams.mixin.ChatScreenAccessor
import com.skydreams.ui.SkydreamsScreen
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.contents.PlainTextContents
import org.lwjgl.glfw.GLFW
import kotlin.math.max

/**
 * Unified In-Game Chat integration powered by the same SocialManager brain as /sd Social.
 * - Purely visual filtering (MC 26.2 native ChatComponent.setVisibleMessageFilter) & display-only decoration
 *   AFTER all Fabric ClientReceiveMessageEvents — 100% zero conflict with SBO, Feesh, RFU, SkyHanni!
 * - Dual-row layout:
 *     - Bottom of chat (compact, auto-hides on `/`): [ ☺ ] [ Social ] [ All ] [ Guild ] [ Party ]
 *     - Top of chat (only when 1+ open DMs exist):    [ ● ★ Friend 2 × ] [ ● Friend2 × ] ...
 */
object InGameChatManager {
    sealed class ChatTab {
        data object All : ChatTab()
        data object Guild : ChatTab()
        data object Party : ChatTab()
        data class DmThread(val username: String) : ChatTab()
    }

    private data class ClickBox(val x: Int, val y: Int, val w: Int, val h: Int, val action: () -> Unit)

    private val FORMATTING_REGEX = Regex("§.")
    private val LEADING_TIMESTAMP_REGEX = Regex("^\\[\\d{1,2}:\\d{2}(?::\\d{2})?\\]\\s*")
    // Matches vanilla & mod-decorated DMs including Best Friend ☆ / Favorite ★ symbols and inline (Nickname)!
    private val DM_LINE_REGEX = Regex(
        "^(?:\\[@\\]\\s*)?(From|To)\\s+" +
            "(?:(?:\\[[^\\]]+\\]|[^\\sA-Za-z0-9_]+)\\s+){0,3}" +
            "([A-Za-z0-9_]{1,16})" +
            "(?:\\s*\\([^)]+\\)|\\s+[^\\sA-Za-z0-9_:]+){0,3}\\s*:\\s*(.+)$",
    )
    private val DM_NOTICE_PHRASES = listOf(
        "that player is not online",
        "you cannot message this player",
        "player not found",
        "you cannot message yourself",
        "you must be friends with",
    )

    private const val HIGHLIGHT_HOLD_MS = 1_200L
    private const val HIGHLIGHT_FADE_MS = 1_500L

    @Volatile
    var activeTab: ChatTab = ChatTab.All
        private set

    @Volatile
    private var highlightedMessage: GuiMessage? = null

    @Volatile
    private var highlightStartedMs: Long = 0L

    @Volatile
    private var pendingJumpTab: ChatTab? = null

    @Volatile
    private var pendingJumpSnippet: String = ""

    private val barClickBoxes = mutableListOf<ClickBox>()
    private val emojiClickBoxes = mutableListOf<ClickBox>()
    private var emojiBounds = intArrayOf(0, 0, 0, 0)
    private var emojiPickerOpen = false
    private var emojiPickerHypixelTab = false
    private var emojiPickerScrollRow = 0
    private var emojiPickerMaxScrollRow = 0
    private var emojiSuggestIndex = 0
    private var pendingTooltip: List<Component>? = null

    fun init() {
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is ChatScreen) return@register

            SocialManager.markUserActivity()
            emojiPickerOpen = false
            emojiPickerHypixelTab = !SocialEmojis.isRfuInstalled
            emojiPickerScrollRow = 0
            emojiSuggestIndex = 0

            // Ensure vanilla's destructive visibleMessageFilter never drops incoming messages!
            Minecraft.getInstance().gui.hud.chat.setVisibleMessageFilter { true }

            val jumpTab = pendingJumpTab
            if (jumpTab != null) {
                val snippet = pendingJumpSnippet
                pendingJumpTab = null
                pendingJumpSnippet = ""
                jumpToMention(jumpTab, snippet, openChatIfClosed = false)
            } else {
                val cur = activeTab
                if (cur is ChatTab.DmThread && SocialManager.openDmTabs().none { it.equals(cur.username, ignoreCase = true) }) {
                    selectTab(ChatTab.All)
                } else {
                    syncSocialActiveState(chatOpen = true)
                    applyChatFilter()
                }
            }

            ScreenEvents.afterExtract(screen).register { scr, graphics, mouseX, mouseY, _ ->
                if (scr !is ChatScreen) return@register
                val cfg = SkydreamsConfig.data
                if (!cfg.chatTabsEnabled && !cfg.chatEmojiPickerInChat) return@register
                renderChatBarOverlay(scr, graphics, mouseX, mouseY)
            }

            ScreenMouseEvents.allowMouseClick(screen).register { scr, event ->
                if (scr !is ChatScreen) return@register true
                SocialManager.markUserActivity()
                val cfg = SkydreamsConfig.data
                if (!cfg.chatTabsEnabled && !cfg.chatEmojiPickerInChat) return@register true
                if (event.button() != 0) return@register true

                val mx = event.x()
                val my = event.y()

                // 1. Floating Emoji Picker / Autocomplete clicks first
                val eb = emojiBounds
                if (eb[2] > 0 && eb[3] > 0) {
                    for (box in emojiClickBoxes) {
                        if (mx >= box.x && mx < box.x + box.w && my >= box.y && my < box.y + box.h) {
                            box.action()
                            return@register false
                        }
                    }
                    if (mx >= eb[0] && mx < eb[0] + eb[2] && my >= eb[1] && my < eb[1] + eb[3]) {
                        return@register false
                    }
                    if (emojiPickerOpen) {
                        emojiPickerOpen = false
                    }
                }

                // 2. Unified Chat Tab Bar clicks (bottom core row + top DM tabs row)
                for (box in barClickBoxes) {
                    if (mx >= box.x && mx < box.x + box.w && my >= box.y && my < box.y + box.h) {
                        box.action()
                        return@register false
                    }
                }
                true
            }

            ScreenMouseEvents.allowMouseScroll(screen).register { scr, mouseX, mouseY, _, verticalAmount ->
                if (scr !is ChatScreen) return@register true
                SocialManager.markUserActivity()
                if (!emojiPickerOpen || emojiPickerMaxScrollRow <= 0) return@register true
                val eb = emojiBounds
                if (mouseX >= eb[0] && mouseX <= eb[0] + eb[2] && mouseY >= eb[1] && mouseY <= eb[1] + eb[3]) {
                    val step = if (verticalAmount > 0) -1 else 1
                    emojiPickerScrollRow = (emojiPickerScrollRow + step).coerceIn(0, emojiPickerMaxScrollRow)
                    return@register false
                }
                true
            }

            ScreenKeyboardEvents.allowKeyPress(screen).register { scr, event ->
                if (scr !is ChatScreen) return@register true
                SocialManager.markUserActivity()
                if (!SkydreamsConfig.data.chatEmojiPickerInChat) return@register true
                val input = (scr as ChatScreenAccessor).`skydreams$getInput`() ?: return@register true
                val text = input.value
                if (!text.startsWith("/")) {
                    val token = SocialEmojis.extractTrailingShortcode(text)
                    val matches = if (token != null && !emojiPickerOpen) SocialEmojis.suggest(token, limit = 6) else emptyList()
                    if (matches.isNotEmpty()) {
                        if (event.key() == GLFW.GLFW_KEY_TAB) {
                            val chosen = matches[emojiSuggestIndex.coerceIn(0, matches.lastIndex)]
                            insertEmojiIntoChatScreen(scr, chosen, replaceShortcode = true)
                            return@register false
                        }
                        if (event.key() == GLFW.GLFW_KEY_UP) {
                            emojiSuggestIndex = (emojiSuggestIndex - 1 + matches.size) % matches.size
                            return@register false
                        }
                        if (event.key() == GLFW.GLFW_KEY_DOWN) {
                            emojiSuggestIndex = (emojiSuggestIndex + 1) % matches.size
                            return@register false
                        }
                    }
                }
                if (event.key() == GLFW.GLFW_KEY_ESCAPE && emojiPickerOpen) {
                    emojiPickerOpen = false
                    return@register false
                }
                true
            }

            ScreenEvents.remove(screen).register {
                emojiPickerOpen = false
                syncSocialActiveState(chatOpen = false)
            }
        }
    }

    fun selectTab(tab: ChatTab) {
        activeTab = tab
        SocialManager.markUserActivity()
        when (tab) {
            is ChatTab.All -> SocialManager.unreadAllMentions = 0
            is ChatTab.Guild -> SocialManager.clearGuildMentions()
            is ChatTab.Party -> SocialManager.unreadPartyMentions = 0
            is ChatTab.DmThread -> SocialManager.markDmRead(tab.username)
        }
        syncSocialActiveState(chatOpen = true)
        applyChatFilter()
        Minecraft.getInstance().gui.hud.chat.resetChatScroll()
    }

    /**
     * Discord-style "Jump to Mention": switches to the mention's channel tab, scrolls chat right to
     * that exact message with surrounding context, and flashes a smooth fading warm gold highlight!
     */
    fun jumpToMention(tab: ChatTab, messageSnippet: String, openChatIfClosed: Boolean = false) {
        val client = Minecraft.getInstance()
        if (openChatIfClosed && !client.gui.hud.chat.isChatFocused) {
            pendingJumpTab = tab
            pendingJumpSnippet = messageSnippet
            SkydreamsCommand.openDeferred(ChatScreen("", false))
            return
        }

        selectTab(tab)
        val chat = client.gui.hud.chat
        val accessor = chat as ChatComponentAccessor
        val lines = accessor.`skydreams$getTrimmedMessages`()
        if (lines.isEmpty()) return

        val needle = FORMATTING_REGEX.replace(messageSnippet, "").trim()
        var matchLineIndex = -1
        var matchedParent: GuiMessage? = null

        // Scan newest -> oldest for the exact message body (falls back to latest [@] mention in this tab)
        if (needle.isNotEmpty()) {
            for (i in lines.indices) {
                val parent = lines[i].parent()
                val text = FORMATTING_REGEX.replace(parent.content().string, "")
                if (text.contains(needle, ignoreCase = true)) {
                    matchLineIndex = i
                    matchedParent = parent
                    break
                }
            }
        }
        if (matchedParent == null) {
            for (i in lines.indices) {
                val parent = lines[i].parent()
                val text = FORMATTING_REGEX.replace(parent.content().string, "")
                if (text.startsWith("[@]")) {
                    matchLineIndex = i
                    matchedParent = parent
                    break
                }
            }
        }

        if (matchedParent != null && matchLineIndex >= 0) {
            val linesPerPage = chat.linesPerPage.coerceAtLeast(1)
            val maxScroll = (lines.size - linesPerPage).coerceAtLeast(0)
            val centered = (matchLineIndex - linesPerPage / 2).coerceIn(0, maxScroll)
            accessor.`skydreams$setChatScrollbarPos`(centered)
            highlightedMessage = matchedParent
            highlightStartedMs = System.currentTimeMillis()
        }
    }

    /**
     * Called per rendered chat line by ChatComponentMixin to draw the fading gold Jump-to-Mention flash.
     */
    fun getHighlightAlpha(line: GuiMessage.Line): Float {
        val target = highlightedMessage ?: return 0f
        if (line.parent() !== target) return 0f
        val elapsed = System.currentTimeMillis() - highlightStartedMs
        if (elapsed < 0L) return 0f
        if (elapsed <= HIGHLIGHT_HOLD_MS) return 1.0f
        val fadeElapsed = elapsed - HIGHLIGHT_HOLD_MS
        if (fadeElapsed >= HIGHLIGHT_FADE_MS) {
            highlightedMessage = null
            return 0f
        }
        val t = (1.0f - (fadeElapsed.toFloat() / HIGHLIGHT_FADE_MS.toFloat())).coerceIn(0f, 1f)
        return t * t
    }

    /**
     * Rebuilds visible trimmedMessages from Minecraft's full lossless allMessages buffer (up to 500 messages).
     * NEVER calls setVisibleMessageFilter with a predicate so zero incoming messages are ever dropped!
     */
    fun applyChatFilter() {
        val chat = Minecraft.getInstance().gui.hud.chat
        (chat as ChatComponentAccessor).`skydreams$refreshTrimmedMessages`()
    }

    /**
     * Called by ChatComponentMixin.addMessageToDisplayQueue to filter ONLY what's shown in the active tab.
     */
    fun matchesActiveTab(content: Component): Boolean {
        if (!SkydreamsConfig.data.chatTabsEnabled) return true
        return matchesTab(activeTab, content)
    }

    private fun syncSocialActiveState(chatOpen: Boolean) {
        if (!chatOpen) {
            SocialManager.activeDmTarget = null
            SocialManager.viewingGuildChat = false
            return
        }
        val tab = activeTab
        SocialManager.activeDmTarget = (tab as? ChatTab.DmThread)?.username
        SocialManager.viewingGuildChat = tab is ChatTab.Guild
    }

    private fun matchesTab(tab: ChatTab, content: Component): Boolean {
        if (tab is ChatTab.All) return true
        val raw = FORMATTING_REGEX.replace(content.string, "").trim()
        val clean = LEADING_TIMESTAMP_REGEX.replaceFirst(raw.removePrefix("[@]").trim(), "").trim()
        val lower = clean.lowercase()
        return when (tab) {
            is ChatTab.All -> true
            is ChatTab.Guild -> lower.startsWith("guild >") || lower.startsWith("officer >")
            is ChatTab.Party -> lower.startsWith("party >")
            is ChatTab.DmThread -> {
                val m = DM_LINE_REGEX.matchEntire(clean)
                if (m != null) {
                    m.groupValues[2].equals(tab.username, ignoreCase = true)
                } else {
                    DM_NOTICE_PHRASES.any { it in lower }
                }
            }
        }
    }

    /**
     * Routes plain chat input typed on an active Guild / Party / DM tab to the vanilla Hypixel command.
     * Slash commands (starting with `/`) and All tab messages are ALWAYS returned untouched!
     */
    fun routeOutgoingInput(rawMessage: String): String {
        val cfg = SkydreamsConfig.data
        if (!cfg.chatTabsEnabled) return rawMessage
        val trimmed = rawMessage.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("/")) return rawMessage

        return when (val tab = activeTab) {
            is ChatTab.All -> rawMessage
            is ChatTab.Guild -> {
                SocialManager.clearGuildMentions()
                "/gc $trimmed"
            }
            is ChatTab.Party -> {
                SocialManager.unreadPartyMentions = 0
                "/pc $trimmed"
            }
            is ChatTab.DmThread -> {
                SocialManager.recordOutgoingDmTarget(tab.username)
                "/msg ${tab.username} $trimmed"
            }
        }
    }

    /**
     * Purely visual display decoration called inside ChatComponent.addServerSystemMessage / addPlayerMessage
     * AFTER all Fabric ClientReceiveMessageEvents have run — 100% invisible to SBO, Feesh, RFU, SkyHanni!
     */
    fun decorateForDisplay(component: Component): Component {
        val cfg = SkydreamsConfig.data
        if (!cfg.chatShowNicknamesInChat && !cfg.chatHighlightMentions) return component

        val clean = FORMATTING_REGEX.replace(component.string, "").trim()
        if (clean.isEmpty() || clean.contains('\n')) return component

        val parsed = SocialManager.extractPlayerChatLine(clean) ?: return component
        val (senderName, body) = parsed
        if (senderName == "__SELF__") return component

        var result: Component = component

        // 1. Gold ★ Favorite Star + Inline Nickname + Hover Note
        if (cfg.chatShowNicknamesInChat) {
            val nick = SocialManager.nicknameFor(senderName)
            val note = SocialManager.noteFor(senderName)
            val addFavStar = SocialManager.isFavorite(senderName) && !clean.contains('☆') && !clean.contains('★')
            if (nick.isNotBlank() || note.isNotBlank() || addFavStar) {
                val injected = booleanArrayOf(false)
                result = injectPlayerDecorations(result, senderName, nick, note, addFavStar, injected)
            }
        }

        // 2. Gold [@] highlight when someone mentions your IGN or a Custom Trigger Word!
        if (cfg.chatHighlightMentions) {
            val myName = Minecraft.getInstance().player?.gameProfile?.name.orEmpty()
            val fromSelf = myName.isNotBlank() && senderName.equals(myName, ignoreCase = true)
            if (!fromSelf && SocialManager.matchesMentionForCurrentPlayer(body)) {
                val badge = Component.literal("[@] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                result = Component.empty().append(badge).append(result)
            }
        }

        return result
    }

    private fun injectPlayerDecorations(
        comp: Component,
        senderName: String,
        nick: String,
        note: String,
        addFavStar: Boolean,
        injected: BooleanArray,
    ): Component {
        val contents = comp.contents
        val base: MutableComponent = if (!injected[0] && contents is PlainTextContents) {
            val text = contents.text()
            val idx = findWholeWordIndex(text, senderName)
            if (idx >= 0) {
                injected[0] = true
                val before = text.substring(0, idx)
                val exactName = text.substring(idx, idx + senderName.length)
                val after = text.substring(idx + senderName.length)

                val container = Component.empty().withStyle(comp.style)
                if (before.isNotEmpty()) container.append(Component.literal(before))
                if (addFavStar) {
                    container.append(
                        Component.literal("★ ").withStyle(
                            Style.EMPTY.withColor(0xFFD155).withBold(false).withItalic(false),
                        ),
                    )
                }
                container.append(Component.literal(exactName))

                if (nick.isNotBlank() || note.isNotBlank()) {
                    val hoverLines = Component.empty()
                    if (nick.isNotBlank()) {
                        hoverLines.append(Component.literal("Nickname: ").withStyle(ChatFormatting.GRAY))
                            .append(Component.literal(nick).withStyle(ChatFormatting.AQUA))
                    }
                    if (note.isNotBlank()) {
                        if (nick.isNotBlank()) hoverLines.append(Component.literal("\n"))
                        hoverLines.append(Component.literal("Note: ").withStyle(ChatFormatting.GOLD))
                            .append(Component.literal(note).withStyle(ChatFormatting.WHITE))
                    }
                    val suffixText = when {
                        nick.isNotBlank() && note.isNotBlank() -> " ($nick ✎)"
                        nick.isNotBlank() -> " ($nick)"
                        else -> " ✎"
                    }
                    val suffixStyle = Style.EMPTY
                        .withColor(if (nick.isNotBlank()) 0x9AA7BE else 0xFFD155)
                        .withBold(false)
                        .withItalic(false)
                        .withHoverEvent(HoverEvent.ShowText(hoverLines))
                    container.append(Component.literal(suffixText).withStyle(suffixStyle))
                }

                if (after.isNotEmpty()) container.append(Component.literal(after))
                container
            } else {
                comp.plainCopy().withStyle(comp.style)
            }
        } else {
            comp.plainCopy().withStyle(comp.style)
        }

        for (sib in comp.siblings) {
            base.append(injectPlayerDecorations(sib, senderName, nick, note, addFavStar, injected))
        }
        return base
    }

    private fun findWholeWordIndex(haystack: String, word: String): Int {
        var from = 0
        while (true) {
            val idx = haystack.indexOf(word, from, ignoreCase = true)
            if (idx < 0) return -1
            val leftOk = idx == 0 || !isWordChar(haystack[idx - 1])
            val rightIdx = idx + word.length
            val rightOk = rightIdx >= haystack.length || !isWordChar(haystack[rightIdx])
            if (leftOk && rightOk) return idx
            from = idx + 1
        }
    }

    private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'

    private fun renderChatBarOverlay(
        screen: ChatScreen,
        graphics: GuiGraphicsExtractor,
        mouseX: Int,
        mouseY: Int,
    ) {
        barClickBoxes.clear()
        emojiClickBoxes.clear()
        emojiBounds = intArrayOf(0, 0, 0, 0)
        pendingTooltip = null

        val cfg = SkydreamsConfig.data
        val client = Minecraft.getInstance()
        val font = client.font
        val screenW = screen.width
        val screenH = screen.height
        val inputBox = (screen as ChatScreenAccessor).`skydreams$getInput`()
        val typingCommand = inputBox?.value?.startsWith("/") == true

        val barH = 14
        val bottomBarY = screenH - 30
        val left = 2

        // ─── 1. BOTTOM BAR: Compact fixed left controls (auto-hides while typing `/`!) ───
        // Exact order: [ All ] [ Guild ] [ Party ] [ Social ] [ ☺ ] — NEVER reaches Hotbar!
        if (!typingCommand) {
            var bx = left

            if (cfg.chatTabsEnabled) {
                val allUnread = SocialManager.unreadAllMentions
                bx = drawChatTabPill(graphics, font, bx, bottomBarY, barH, "All", activeTab is ChatTab.All, 0xFFE2ECFF.toInt(), allUnread, mouseX, mouseY) {
                    if (allUnread > 0) jumpToMention(ChatTab.All, SocialManager.latestAllMentionText)
                    else selectTab(ChatTab.All)
                } + 3

                val guildUnread = SocialManager.unreadGuildMentions
                bx = drawChatTabPill(
                    graphics,
                    font,
                    bx,
                    bottomBarY,
                    barH,
                    "Guild",
                    activeTab is ChatTab.Guild,
                    0xFF5CE1FF.toInt(),
                    guildUnread,
                    mouseX,
                    mouseY,
                ) {
                    if (guildUnread > 0) jumpToMention(ChatTab.Guild, SocialManager.latestGuildMentionText)
                    else selectTab(ChatTab.Guild)
                } + 3

                val partyUnread = SocialManager.unreadPartyMentions
                bx = drawChatTabPill(
                    graphics,
                    font,
                    bx,
                    bottomBarY,
                    barH,
                    "Party",
                    activeTab is ChatTab.Party,
                    0xFF8CE8FF.toInt(),
                    partyUnread,
                    mouseX,
                    mouseY,
                ) {
                    if (partyUnread > 0) jumpToMention(ChatTab.Party, SocialManager.latestPartyMentionText)
                    else selectTab(ChatTab.Party)
                } + 3

                val socLabel = "Social"
                val socW = font.width(socLabel) + 10
                val socHover = mouseX in bx until (bx + socW) && mouseY in bottomBarY until (bottomBarY + barH)
                graphics.fill(bx, bottomBarY, bx + socW, bottomBarY + barH, if (socHover) 0xDD22384C.toInt() else 0xBB101522.toInt())
                graphics.outline(bx, bottomBarY, socW, barH, if (socHover) 0xFF55FFAA.toInt() else 0x883A4A66.toInt())
                graphics.text(font, socLabel, bx + 5, bottomBarY + 3, 0xFF7BFFBE.toInt(), false)
                if (socHover) {
                    pendingTooltip = listOf(Component.literal("Open SkyDreams Social (Friends / Guild / Start DM)").withStyle(ChatFormatting.GREEN))
                }
                barClickBoxes += ClickBox(bx, bottomBarY, socW, barH) {
                    val tab = activeTab
                    val sub = if (tab is ChatTab.Guild) SocialSubTab.GUILD else SocialSubTab.FRIENDS
                    val dmTarget = (tab as? ChatTab.DmThread)?.username
                    SkydreamsCommand.openDeferred(SkydreamsScreen(initialSocialTab = sub, initialDmTarget = dmTarget))
                }
                bx += socW + 3
            }

            if (cfg.chatEmojiPickerInChat) {
                val emW = 16
                val emHover = mouseX in bx until (bx + emW) && mouseY in bottomBarY until (bottomBarY + barH)
                graphics.fill(
                    bx,
                    bottomBarY,
                    bx + emW,
                    bottomBarY + barH,
                    when {
                        emojiPickerOpen -> 0xEE2B4163.toInt()
                        emHover -> 0xDD223048.toInt()
                        else -> 0xBB101522.toInt()
                    },
                )
                graphics.outline(bx, bottomBarY, emW, barH, if (emojiPickerOpen || emHover) 0xFFFFD155.toInt() else 0x883A4A66.toInt())
                graphics.text(font, "☺", bx + (emW - font.width("☺")) / 2, bottomBarY + 3, 0xFFFFDF7A.toInt(), false)
                barClickBoxes += ClickBox(bx, bottomBarY, emW, barH) {
                    emojiPickerOpen = !emojiPickerOpen
                }
            }
        }

        // ─── 2. TOP OF CHAT BOX: Synced Open DM Tabs ([ ● ★ RiftMommy 2 × ] [ ● D1_No × ]) ───
        // Only appears when 1+ open DMs exist — infinite room, ZERO Hotbar or `/` collision!
        val openTabs = SocialManager.openDmTabs()
        if (cfg.chatTabsEnabled && openTabs.isNotEmpty()) {
            val opts = client.options
            val chatH = (ChatComponent.getHeight(opts.chatHeightFocused().get()) * opts.chatScale().get()).toInt()
            val topBarY = (screenH - 40 - chatH - 16).coerceIn(6, screenH - 72)
            val maxRight = screenW - 6
            var tx = left

            for (friendName in openTabs) {
                val nick = SocialManager.nicknameFor(friendName)
                val note = SocialManager.noteFor(friendName)
                val isFav = SocialManager.isFavorite(friendName)
                val friend = SocialManager.findPlayer(friendName)
                val dotCol = friend?.presence?.dotColor ?: SocialPresence.ONLINE.dotColor
                val unread = SocialManager.unreadDmCount(friendName)
                val isActive = (activeTab as? ChatTab.DmThread)?.username.equals(friendName, ignoreCase = true)

                val displayLabel = trimToWidth(font, nick.ifBlank { friendName }, 74)
                val starW = if (isFav) font.width("★") + 2 else 0
                val unreadStr = if (unread > 0) (if (unread > 9) "9+" else "$unread") else ""
                val unreadW = if (unreadStr.isNotEmpty()) font.width(unreadStr) + 6 else 0
                val closeW = 9
                val tabW = 9 + starW + font.width(displayLabel) + unreadW + closeW + 4
                if (tx + tabW > maxRight) break

                val tabHover = mouseX in tx until (tx + tabW) && mouseY in topBarY until (topBarY + barH)
                val closeX = tx + tabW - closeW - 1
                val closeHover = mouseX in closeX until (tx + tabW) && mouseY in topBarY until (topBarY + barH)

                val bg = when {
                    isActive -> 0xEE1F3448.toInt()
                    tabHover -> 0xDD1A2638.toInt()
                    else -> 0xCC101522.toInt()
                }
                val border = if (isActive) 0xFF55FFAA.toInt() else 0x883A4A66.toInt()
                graphics.fill(tx, topBarY, tx + tabW, topBarY + barH, bg)
                graphics.outline(tx, topBarY, tabW, barH, border)
                if (isActive) {
                    graphics.fill(tx + 1, topBarY + 1, tx + tabW - 1, topBarY + 2, 0xFF55FFAA.toInt())
                }

                // Presence dot + optional gold ★ Favorite star + name/nickname
                graphics.fill(tx + 4, topBarY + 5, tx + 7, topBarY + 8, dotCol)
                var nameX = tx + 9
                if (isFav) {
                    graphics.text(font, "★", nameX, topBarY + 3, 0xFFFFD155.toInt(), false)
                    nameX += starW
                }
                val textCol = if (isActive) 0xFFFFFFFF.toInt() else (friend?.nameColor ?: 0xFFB8C4DA.toInt())
                graphics.text(font, displayLabel, nameX, topBarY + 3, textCol, false)

                if (unreadStr.isNotEmpty()) {
                    val ux = closeX - unreadW + 1
                    val ubw = font.width(unreadStr) + 4
                    graphics.fill(ux, topBarY + 2, ux + ubw, topBarY + 11, 0xFFE63946.toInt())
                    graphics.text(font, unreadStr, ux + 2, topBarY + 3, 0xFFFFFFFF.toInt(), false)
                }

                graphics.text(font, "×", closeX + 2, topBarY + 3, if (closeHover) 0xFFFF5F5F.toInt() else 0xFF8C96AA.toInt(), false)

                if (tabHover) {
                    val lines = mutableListOf<Component>()
                    val starPrefix = if (isFav) "★ " else ""
                    val title = if (nick.isNotBlank()) "$starPrefix$friendName ($nick)" else "$starPrefix$friendName"
                    lines += Component.literal(title).withStyle { it.withColor((friend?.nameColor ?: 0xFF5CE1FF.toInt()) and 0xFFFFFF) }
                    val status = when {
                        friend == null -> "Online"
                        friend.presence == SocialPresence.OFFLINE -> SocialManager.formatOfflineAgo(friend.lastSeenOnlineMs)
                        else -> friend.location
                    }
                    lines += Component.literal(status).withStyle(if (friend?.presence == SocialPresence.OFFLINE) ChatFormatting.RED else ChatFormatting.GREEN)
                    if (note.isNotBlank()) {
                        lines += Component.literal("Note: $note").withStyle(ChatFormatting.GRAY)
                    }
                    lines += Component.literal("Typing here auto-sends /msg $friendName").withStyle(ChatFormatting.DARK_GRAY)
                    pendingTooltip = lines
                }

                barClickBoxes += ClickBox(closeX, topBarY, closeW + 1, barH) {
                    val next = SocialManager.closeDmTab(friendName)
                    if (isActive) {
                        selectTab(if (next != null) ChatTab.DmThread(next) else ChatTab.All)
                    }
                }
                barClickBoxes += ClickBox(tx, topBarY, (closeX - tx).coerceAtLeast(8), barH) {
                    selectTab(ChatTab.DmThread(friendName))
                }

                tx += tabW + 3
            }

            // Compact offline warning pill right beside the top DM tabs if active friend is offline
            val curDm = activeTab as? ChatTab.DmThread
            if (curDm != null) {
                val f = SocialManager.findPlayer(curDm.username)
                if (f != null && f.presence == SocialPresence.OFFLINE) {
                    val warn = "⚠ Offline"
                    val warnW = font.width(warn) + 8
                    if (tx + warnW <= maxRight) {
                        graphics.fill(tx, topBarY, tx + warnW, topBarY + barH, 0xCC4A181C.toInt())
                        graphics.outline(tx, topBarY, warnW, barH, 0xFFFF5F5F.toInt())
                        graphics.text(font, warn, tx + 4, topBarY + 3, 0xFFFFB0B0.toInt(), false)
                    }
                }
            }
        }

        // ─── 3. Floating Emoji Picker OR Live :shortcode Autocomplete (left-anchored above bottom bar!) ───
        if (cfg.chatEmojiPickerInChat && !typingCommand) {
            renderChatEmojiOverlay(screen, graphics, font, bottomBarY, mouseX, mouseY)
        }

        pendingTooltip?.let { lines ->
            graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY)
        }
    }

    private fun drawChatTabPill(
        graphics: GuiGraphicsExtractor,
        font: Font,
        x: Int,
        y: Int,
        h: Int,
        label: String,
        active: Boolean,
        accent: Int,
        unread: Int,
        mouseX: Int,
        mouseY: Int,
        onClick: () -> Unit,
    ): Int {
        val unreadStr = if (unread > 0) (if (unread > 9) "9+" else "$unread") else ""
        val unreadW = if (unreadStr.isNotEmpty()) font.width(unreadStr) + 6 else 0
        val w = font.width(label) + 10 + unreadW
        val hover = mouseX in x until (x + w) && mouseY in y until (y + h)
        val bg = when {
            active -> 0xEE1F3248.toInt()
            hover -> 0xDD1A2638.toInt()
            else -> 0xBB101522.toInt()
        }
        graphics.fill(x, y, x + w, y + h, bg)
        graphics.outline(x, y, w, h, if (active) accent else 0x883A4A66.toInt())
        if (active) {
            graphics.fill(x + 1, y + 1, x + w - 1, y + 2, accent)
        }
        graphics.text(font, label, x + 5, y + 3, if (active) 0xFFFFFFFF.toInt() else accent, false)

        if (unreadStr.isNotEmpty()) {
            val bx = x + font.width(label) + 7
            val bw = font.width(unreadStr) + 4
            graphics.fill(bx, y + 2, bx + bw, y + 11, 0xFFE63946.toInt())
            graphics.text(font, unreadStr, bx + 2, y + 3, 0xFFFFFFFF.toInt(), false)
        }

        barClickBoxes += ClickBox(x, y, w, h, onClick)
        return x + w
    }

    private fun insertEmojiIntoChatScreen(screen: ChatScreen, entry: EmojiEntry, replaceShortcode: Boolean) {
        val input = (screen as ChatScreenAccessor).`skydreams$getInput`() ?: return
        val cur = input.value
        val next = if (replaceShortcode) {
            val token = SocialEmojis.extractTrailingShortcode(cur)
            if (token != null) cur.dropLast(token.length) + entry.insertText + " " else cur + entry.insertText + " "
        } else {
            val sep = if (cur.isNotEmpty() && !cur.endsWith(" ")) " " else ""
            cur + sep + entry.insertText + " "
        }
        input.value = next.take(256)
        input.moveCursorToEnd(false)
        emojiSuggestIndex = 0
    }

    private fun drawRawShortcode(graphics: GuiGraphicsExtractor, font: Font, code: String, x: Int, y: Int, maxW: Int, color: Int) {
        val trimmed = trimToWidth(font, code, maxW)
        if (trimmed.length >= 2 && trimmed.startsWith(":")) {
            val cw = font.width(":")
            graphics.text(font, ":", x, y, color, false)
            graphics.text(font, trimmed.substring(1), x + cw, y, color, false)
        } else {
            graphics.text(font, trimmed, x, y, color, false)
        }
    }

    private fun renderChatEmojiOverlay(
        screen: ChatScreen,
        graphics: GuiGraphicsExtractor,
        font: Font,
        barY: Int,
        mouseX: Int,
        mouseY: Int,
    ) {
        if (emojiPickerOpen) {
            val rfuList = SocialEmojis.rfuEmojis()
            val popW = 212
            val popH = 122
            val px = 4
            val py = (barY - popH - 4).coerceAtLeast(4)
            emojiBounds = intArrayOf(px, py, popW, popH)

            graphics.fill(px + 2, py + 2, px + popW + 2, py + popH + 2, 0x88000000.toInt())
            graphics.fill(px, py, px + popW, py + popH, 0xF5121723.toInt())
            graphics.outline(px, py, popW, popH, 0xFF4A5D82.toInt())

            val tabY = py + 4
            val rfuLbl = if (rfuList.isNotEmpty()) "RFU (${rfuList.size})" else "RFU"
            val t1W = font.width(rfuLbl) + 10
            val t2W = font.width("Hypixel") + 10
            val t1Act = !emojiPickerHypixelTab

            graphics.fill(px + 5, tabY, px + 5 + t1W, tabY + 13, if (t1Act) 0xFF284163.toInt() else 0xFF171E2E.toInt())
            graphics.outline(px + 5, tabY, t1W, 13, if (t1Act) 0xFFFFD155.toInt() else 0xFF33415C.toInt())
            graphics.text(font, rfuLbl, px + 10, tabY + 3, if (t1Act) 0xFFFFE79A.toInt() else 0xFF98A6BE.toInt(), false)
            emojiClickBoxes += ClickBox(px + 5, tabY, t1W, 13) {
                emojiPickerHypixelTab = false
                emojiPickerScrollRow = 0
            }

            val t2X = px + 9 + t1W
            graphics.fill(t2X, tabY, t2X + t2W, tabY + 13, if (!t1Act) 0xFF284163.toInt() else 0xFF171E2E.toInt())
            graphics.outline(t2X, tabY, t2W, 13, if (!t1Act) 0xFF55FFAA.toInt() else 0xFF33415C.toInt())
            graphics.text(font, "Hypixel", t2X + 5, tabY + 3, if (!t1Act) 0xFF8CFFCA.toInt() else 0xFF98A6BE.toInt(), false)
            emojiClickBoxes += ClickBox(t2X, tabY, t2W, 13) {
                emojiPickerHypixelTab = true
                emojiPickerScrollRow = 0
            }

            val closeX = px + popW - 14
            val closeHov = mouseX in closeX until (closeX + 12) && mouseY in tabY until (tabY + 13)
            graphics.text(font, "×", closeX + 2, tabY + 3, if (closeHov) 0xFFFF5F5F.toInt() else 0xFF8C96AA.toInt(), false)
            emojiClickBoxes += ClickBox(closeX, tabY, 12, 13) { emojiPickerOpen = false }

            val gridTop = tabY + 17
            val gridBottom = py + popH - 4
            if (!emojiPickerHypixelTab) {
                if (rfuList.isEmpty()) {
                    emojiPickerMaxScrollRow = 0
                    var my = gridTop + 4
                    for (seq in font.split(Component.literal("Install RiccioFishingUtils (RFU) to use RFU emotes here!"), popW - 14)) {
                        graphics.text(font, seq, px + 7, my, 0xFF98A6BE.toInt(), false)
                        my += font.lineHeight + 2
                    }
                } else {
                    val cols = 8
                    val visibleRows = 4
                    val totalRows = (rfuList.size + cols - 1) / cols
                    emojiPickerMaxScrollRow = (totalRows - visibleRows).coerceAtLeast(0)
                    emojiPickerScrollRow = emojiPickerScrollRow.coerceIn(0, emojiPickerMaxScrollRow)
                    val sb = if (emojiPickerMaxScrollRow > 0) 5 else 0
                    val cellW = (popW - 10 - sb) / cols
                    val cellH = 22
                    val start = emojiPickerScrollRow * cols
                    val end = minOf(rfuList.size, start + cols * visibleRows)
                    for (idx in start until end) {
                        val entry = rfuList[idx]
                        val rel = idx - start
                        val cx = px + 5 + (rel % cols) * cellW
                        val cy = gridTop + (rel / cols) * cellH
                        if (cy + cellH > gridBottom + 2) break
                        val hov = mouseX in cx until (cx + cellW - 1) && mouseY in cy until (cy + cellH - 1)
                        if (hov) {
                            graphics.fill(cx, cy, cx + cellW - 1, cy + cellH - 1, 0xFF2A3B58.toInt())
                            graphics.outline(cx, cy, cellW - 1, cellH - 1, 0xFFFFD155.toInt())
                            pendingTooltip = listOf(
                                Component.literal(entry.displayName).withStyle(ChatFormatting.YELLOW),
                                Component.literal("Alias: ${entry.alias}").withStyle(ChatFormatting.GRAY),
                            )
                        }
                        val dw = font.width(entry.display)
                        graphics.text(font, entry.display, cx + (cellW - 1 - dw) / 2, cy + (cellH - 1 - font.lineHeight) / 2, 0xFFFFFFFF.toInt(), false)
                        emojiClickBoxes += ClickBox(cx, cy, cellW - 1, cellH - 1) {
                            insertEmojiIntoChatScreen(screen, entry, replaceShortcode = false)
                        }
                    }
                    if (emojiPickerMaxScrollRow > 0) {
                        val trackH = (gridBottom - gridTop).coerceAtLeast(16)
                        val thumbH = max(12, (trackH * visibleRows) / totalRows)
                        val thumbY = gridTop + ((trackH - thumbH) * emojiPickerScrollRow) / emojiPickerMaxScrollRow
                        graphics.fill(px + popW - 5, gridTop, px + popW - 3, gridBottom, 0x44000000)
                        graphics.fill(px + popW - 5, thumbY, px + popW - 3, thumbY + thumbH, 0xCCFFD155.toInt())
                    }
                }
            } else {
                val list = SocialEmojis.hypixelEmojis
                val cols = 2
                val visibleRows = 6
                val totalRows = (list.size + cols - 1) / cols
                emojiPickerMaxScrollRow = (totalRows - visibleRows).coerceAtLeast(0)
                emojiPickerScrollRow = emojiPickerScrollRow.coerceIn(0, emojiPickerMaxScrollRow)
                val sb = if (emojiPickerMaxScrollRow > 0) 5 else 0
                val cellW = (popW - 12 - sb) / cols
                val cellH = 15
                val start = emojiPickerScrollRow * cols
                val end = minOf(list.size, start + cols * visibleRows)
                for (idx in start until end) {
                    val entry = list[idx]
                    val rel = idx - start
                    val cx = px + 5 + (rel % cols) * (cellW + 2)
                    val cy = gridTop + (rel / cols) * cellH
                    if (cy + cellH > gridBottom + 2) break
                    val hov = mouseX in cx until (cx + cellW) && mouseY in cy until (cy + cellH - 1)
                    graphics.fill(cx, cy, cx + cellW, cy + cellH - 1, if (hov) 0xFF283B58.toInt() else 0xFF171E2D.toInt())
                    if (hov) {
                        graphics.outline(cx, cy, cellW, cellH - 1, 0xFF55FFAA.toInt())
                        pendingTooltip = listOf(Component.literal("${entry.display} — ${entry.displayName}").withStyle(ChatFormatting.AQUA))
                    }
                    val prev = trimToWidth(font, entry.display, 26)
                    graphics.text(font, prev, cx + 3, cy + 3, 0xFFFFFFFF.toInt(), false)
                    val lblX = cx + 5 + font.width(prev)
                    drawRawShortcode(graphics, font, entry.code, lblX, cy + 3, (cx + cellW - lblX - 2).coerceAtLeast(16), if (hov) 0xFFFFFFFF.toInt() else 0xFFB8C6DE.toInt())
                    emojiClickBoxes += ClickBox(cx, cy, cellW, cellH - 1) {
                        insertEmojiIntoChatScreen(screen, entry, replaceShortcode = false)
                    }
                }
                if (emojiPickerMaxScrollRow > 0) {
                    val trackH = (gridBottom - gridTop).coerceAtLeast(16)
                    val thumbH = max(12, (trackH * visibleRows) / totalRows)
                    val thumbY = gridTop + ((trackH - thumbH) * emojiPickerScrollRow) / emojiPickerMaxScrollRow
                    graphics.fill(px + popW - 5, gridTop, px + popW - 3, gridBottom, 0x44000000)
                    graphics.fill(px + popW - 5, thumbY, px + popW - 3, thumbY + thumbH, 0xCC55FFAA.toInt())
                }
            }
            return
        }

        // Live :shortcode autocomplete right above the Bottom Bar on the left
        val input = (screen as ChatScreenAccessor).`skydreams$getInput`() ?: return
        val text = input.value
        if (text.startsWith("/")) return
        val token = SocialEmojis.extractTrailingShortcode(text) ?: return
        val matches = SocialEmojis.suggest(token, limit = 6)
        if (matches.isEmpty()) return
        emojiSuggestIndex = emojiSuggestIndex.coerceIn(0, matches.lastIndex)

        val rowH = 15
        val popW = 192
        val popH = matches.size * rowH + 14
        val px = 4
        val py = (barY - popH - 4).coerceAtLeast(4)
        emojiBounds = intArrayOf(px, py, popW, popH)

        graphics.fill(px + 2, py + 2, px + popW + 2, py + popH + 2, 0x88000000.toInt())
        graphics.fill(px, py, px + popW, py + popH, 0xF5121723.toInt())
        graphics.outline(px, py, popW, popH, 0xFF4B5E82.toInt())
        graphics.text(font, "Tab / Click to insert", px + 5, py + 3, 0xFF7B879E.toInt(), false)

        var ry = py + 13
        for ((idx, entry) in matches.withIndex()) {
            val hov = mouseX in (px + 2) until (px + popW - 2) && mouseY in ry until (ry + rowH)
            val active = hov || idx == emojiSuggestIndex
            if (active) {
                graphics.fill(px + 2, ry, px + popW - 2, ry + rowH, 0xFF263854.toInt())
            }
            graphics.text(font, entry.display, px + 6, ry + 3, 0xFFFFFFFF.toInt(), false)
            val codeX = px + 22 + (font.width(entry.display) - 10).coerceAtLeast(0)
            val tag = if (entry.isHypixel) "${entry.code} [Hypixel]" else entry.code
            drawRawShortcode(graphics, font, tag, codeX, ry + 3, (px + popW - codeX - 4).coerceAtLeast(30), if (active) 0xFFFFE79A.toInt() else 0xFFB8C4DA.toInt())
            emojiClickBoxes += ClickBox(px + 2, ry, popW - 4, rowH) {
                insertEmojiIntoChatScreen(screen, entry, replaceShortcode = true)
            }
            ry += rowH
        }
    }

    private fun trimToWidth(font: Font, text: String, maxW: Int): String {
        if (font.width(text) <= maxW) return text
        val ellipsis = "..."
        val target = (maxW - font.width(ellipsis)).coerceAtLeast(8)
        return font.plainSubstrByWidth(text, target) + ellipsis
    }
}
