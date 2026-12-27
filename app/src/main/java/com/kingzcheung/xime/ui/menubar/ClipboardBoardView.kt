package com.kingzcheung.xime.ui.menubar

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import com.kingzcheung.xime.ui.common.CompactActionMenu
import com.kingzcheung.xime.ui.common.CompactActionMenuEntry
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.kingzcheung.xime.ui.settings.idleBorderAlpha
import com.kingzcheung.xime.ui.settings.isNearBlack
import com.kingzcheung.xime.ui.theme.liquidGlassEdge
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.focused
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.kingzcheung.xime.clipboard.*
import com.kingzcheung.xime.ui.keyboard.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private data class ClipboardMenuAnchor(val bounds: Rect = Rect.Zero, val occupied: List<Rect> = emptyList(),
    val preferSide: Boolean = true, val corner: Dp = 8.dp)

/** 剪贴板/常用语面板在折叠态下的已知稳定高度（不含候选栏），防止关闭搜索首帧高度抖动引起右侧列宽跳变。 */
internal val LocalClipboardCollapsedBoardHeightDp = staticCompositionLocalOf<Float?> { null }

internal fun resolveClipboardBaseBoardHeightDp(
    measuredHeightDp: Float,
    measuredCollapsedHeightDp: Float,
    expectedCollapsedBoardHeightDp: Float?,
): Float {
    if (expectedCollapsedBoardHeightDp != null && expectedCollapsedBoardHeightDp > 1f) {
        return expectedCollapsedBoardHeightDp
    }
    return if (measuredCollapsedHeightDp > 0f) {
        minOf(measuredHeightDp, measuredCollapsedHeightDp)
    } else {
        measuredHeightDp
    }.coerceAtLeast(1f)
}

/** Corner of a record card; the long-press highlight uses the same one so its outline matches the card. */
internal fun clipboardCardCorner(oneLine: Boolean): Dp = if (oneLine) 10.dp else 12.dp
private data class ClipboardItemMenuAnchor(val card: ClipboardCard, val position: ClipboardMenuAnchor)

@Composable
internal fun ConnectedClipboardBoard(
    textItems: List<ClipboardItem>, initialImages: Boolean, expanded: Boolean,
    onBack: () -> Unit, onQuickSend: () -> Unit, onSelectText: (String) -> Unit,
    onRemoveText: (List<Long>) -> Unit, onAddQuick: (Long) -> Unit, onSplit: (String, Long) -> Unit,
    onImageSelect: (ClipboardImage) -> Unit, onImageShare: (ClipboardImage, String?) -> Unit,
    onSystemPaste: () -> Unit, onPullRemote: (() -> Unit)?, modifier: Modifier = Modifier,
    onAddPinned: (() -> Unit)? = null, onEditText: ((Long, String, String) -> Unit)? = null,
    onAddFavorite: ((returnToFavorites: Boolean) -> Unit)? = null,
    onEditFavoriteText: ((Long, String, String, String) -> Unit)? = null,
    onFavoritesModeChange: ((Boolean) -> Unit)? = null,
    onOpenSearch: (() -> Unit)? = null,
    onRecognizeDocument: (() -> Unit)? = null,
    /** 长按菜单的「翻译」：交给 AI 改写的翻译；null（没装或没开 AI 改写）不显示这一项。 */
    onTranslateText: ((String) -> Unit)? = null,
    /** The search view above the keyboard hands its query on to the board when Enter is pressed. */
    keepQueryOnDispose: Boolean = false,
    /** The keyboard search field, typed live (composition included); null when the board is not searching from it. */
    liveQuery: ClipboardLiveQuery? = null,
    /** False in a short search results area (phone landscape): no category row, records only. */
    showControls: Boolean = true,
    initialFavorites: Boolean = false,
    onHapticFeedback: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val store = remember(context) { ClipboardImages.getInstance(context) }
    val prefs = remember(context) { context.getSharedPreferences("clipboard_board", Context.MODE_PRIVATE) }
    // Image items and their source mode must reach Compose atomically.
    val imageBoard by store.boardSnapshot.collectAsState()
    val images = imageBoard.images
    val galleryPhotosEnabled = imageBoard.galleryPhotosEnabled
    val photoAccess = imageBoard.screenshotsEnabled
    val failure by store.pasteFailure.collectAsState()
    val screenshotsNeedAccess by store.screenshotsNeedAccess.collectAsState()
    var storedPins by remember { mutableStateOf(prefs.getStringSet("pins", emptySet()).orEmpty().toSet()) }
    var pendingTextPins by remember { mutableStateOf(emptyMap<Long, Boolean>()) }
    var pendingPinJobs by remember { mutableStateOf(emptyMap<Long, Job>()) }
    val scope = rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { store.refresh() }
    LaunchedEffect(Unit) { store.refresh() }
    val manager = remember(context) { ClipboardManager.getInstance(context) }
    // 短信里点链接、电话「复制」时键盘可能一直没收起，监听又没读到：首帧先渲染已有内存快照，
    // 下一帧再补读系统剪贴板，避免 provider IPC / getType() 阻塞面板首帧弹出（用户 11-03）。
    LaunchedEffect(manager) {
        androidx.compose.runtime.withFrameNanos { }
        runCatching { manager.readMissedCopy(boardOpened = true) }
    }
    val favoriteStore = remember(context) { ClipboardFavoriteStore.getInstance(context) }
    val favoriteCards by favoriteStore.items.collectAsState()
    val favoritePins by favoriteStore.pinnedKeys.collectAsState()
    var favoritesMode by remember(initialImages, initialFavorites, showControls, liveQuery) {
        mutableStateOf(
            when {
                liveQuery != null -> favoriteStore.isSearchInFavorites()
                showControls -> initialFavorites
                else -> false
            }
        )
    }
    val unpinnedTotal by manager.unpinnedCount.collectAsState()
    val room by manager.room.collectAsState()
    // 手动开的无痕（不含密码框、剪贴板搜索自动生效的那种）：面板顶上说明新复制的为什么没进来。
    val incognito = com.kingzcheung.xime.ui.keyboard.rememberQuickToggleStates().incognito
    // Older history is read page by page while open; closing returns to the first page.
    DisposableEffect(manager) { onDispose { manager.resetHistoryWindow() } }
    val cardMaxLines = remember(prefs) { clipboardCardMaxLines(prefs.getInt(CLIPBOARD_CARD_MAX_LINES_KEY, 4)) }
    val cardTextPercent = remember(prefs) { clipboardCardTextPercent(prefs.getInt(CLIPBOARD_CARD_TEXT_SIZE_KEY, 100)) }
    val imageHeight = remember(prefs) { clipboardImageHeight(prefs.getString(CLIPBOARD_IMAGE_HEIGHT_KEY, null)) }
    val recentImageCount = remember(prefs) { clipboardRecentImageCount(prefs.getInt(CLIPBOARD_RECENT_IMAGE_COUNT_KEY, 4)) }
    // 平铺 / 列表，顶栏按钮切换，记住上次选的（用户 11-14）。
    var listLayout by remember(prefs) { mutableStateOf(prefs.getBoolean(CLIPBOARD_LIST_LAYOUT_KEY, false)) }
    var closeAfterPaste by remember(prefs) { mutableStateOf(clipboardClosesAfterPaste(prefs)) }
    // A search submitted from the keyboard search bar shows only its matches (fixed records too).
    val boardQuery by manager.boardQuery.collectAsState()
    val activeQuery = remember(liveQuery, boardQuery) {
        when {
            liveQuery != null -> if (liveQuery.isBlank) null else liveQuery
            boardQuery.isNotBlank() -> ClipboardLiveQuery(boardQuery)
            else -> null
        }
    }
    val activeQueryKey = activeQuery?.let { "${it.text}\u0000${it.composing}\u0000${it.t9}" }
    val initialCachedText = remember(activeQueryKey) {
        if (liveQuery == null && activeQuery != null) {
            manager.lastSearchCache?.takeIf { it.first == activeQuery.text.trim() }?.second
        } else null
    }
    var dbSearchResults by remember { mutableStateOf<List<ClipboardItem>?>(initialCachedText) }
    var dbSearchKey by remember { mutableStateOf<String?>(if (initialCachedText != null) activeQueryKey else null) }
    LaunchedEffect(activeQueryKey, textItems) {
        val query = activeQuery
        if (query == null) {
            dbSearchResults = null
            dbSearchKey = null
            return@LaunchedEffect
        }
        dbSearchResults = if (liveQuery != null) manager.search(query) else manager.search(query.text)
        dbSearchKey = activeQueryKey
    }
    DisposableEffect(manager) { onDispose { if (!keepQueryOnDispose) manager.boardQuery.value = "" } }
    // 0ms 同步内存先筛当前已加载记录（仅非收藏标签且 DB 尚未返回匹配结果时执行，避免无用扫描）；
    // 后台数据库返回更早历史记录后再无缝合入。
    val hasFreshDbSearch = activeQuery != null && dbSearchResults != null && dbSearchKey == activeQueryKey
    val instantTextMatches = remember(textItems, activeQueryKey, favoritesMode, hasFreshDbSearch) {
        val query = activeQuery ?: return@remember null
        if (favoritesMode || hasFreshDbSearch) return@remember null
        filterClipboardItemsInMemory(textItems, query)
    }
    val shownText = when {
        activeQuery == null -> textItems
        hasFreshDbSearch -> dbSearchResults!!
        initialCachedText != null -> initialCachedText
        else -> instantTextMatches.orEmpty()
    }
    val shownFavorites = remember(favoriteCards, activeQueryKey, favoritesMode) {
        if (!favoritesMode) return@remember favoriteCards
        val query = activeQuery ?: return@remember favoriteCards
        favoriteStore.search(query)
    }
    // 数据库查询尚未完成当前词条时标记 searchPending：内存先命中会立即展示，未命中时避免提前闪现“没有找到”。
    val searchPending = activeQuery != null && !favoritesMode && !hasFreshDbSearch
    val pins = remember(shownText, storedPins, pendingTextPins) {
        clipboardPinnedKeys(shownText, storedPins, pendingTextPins)
    }
    LaunchedEffect(textItems, pendingPinJobs) {
        val inFlight = pendingTextPins.filterKeys { it in pendingPinJobs }
        val completed = pendingTextPins.filterKeys { it !in pendingPinJobs }
        pendingTextPins = inFlight + pendingClipboardTextPins(textItems, completed)
    }
    val savedFavoritesTabKey = remember(prefs) { prefs.getString(FAVORITES_LAST_TAB_KEY, null) }
    ClipboardBoardView(shownText, if (activeQuery != null) emptyList() else images, initialImages, expanded, pins, photoAccess, failure,
        onBack, onQuickSend, onSelectText, onImageSelect,
        onSplit = onSplit,
        onAddQuick,
        onPinsChange = { updated ->
            val changedTextPins = ((pins - updated) + (updated - pins)).mapNotNull { key ->
                key.takeIf { it.startsWith("text:") }?.removePrefix("text:")?.toLongOrNull()
                    ?.let { id -> id to (key in updated) }
            }.toMap()
            pendingTextPins = pendingTextPins + changedTextPins
            storedPins = updated.filterTo(mutableSetOf()) { it.startsWith("image:") }
            synchronized(prefs) {
                val unmigratedTextPins = prefs.getStringSet("pins", emptySet()).orEmpty()
                    .filterTo(mutableSetOf()) { it.startsWith("text:") }
                prefs.edit().putStringSet("pins", storedPins + unmigratedTextPins).apply()
            }
            val manager = ClipboardManager.getInstance(context)
            changedTextPins.forEach { (id, pinned) ->
                val job = manager.setClipboardPinned(id, pinned)
                pendingPinJobs = pendingPinJobs + (id to job)
                scope.launch {
                    job.join()
                    if (pendingPinJobs[id] === job) {
                        if (job.isCancelled) {
                            pendingTextPins = pendingTextPins - id
                            Toast.makeText(context, "无法保存固定状态，请重试", Toast.LENGTH_SHORT).show()
                        }
                        pendingPinJobs = pendingPinJobs - id
                    }
                }
            }
        },
        onRemove = { cards ->
            onRemoveText(cards.filterIsInstance<ClipboardCard.Text>().map { it.item.id })
            store.removeImages(cards.filterIsInstance<ClipboardCard.Image>().map { it.item.uri }.toSet())
        },
        onPhotoAccess = {
            if (store.recentScreenshotsEnabled()) store.enableRecentScreenshots(false)
            else context.startActivity(Intent(context, ImageAccessActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        },
        onPick = { context.startActivity(Intent(context, ImageAccessActivity::class.java)
            .putExtra("pick_image", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
        onSystemPaste = onSystemPaste, onShare = onImageShare, onPullRemote = onPullRemote, modifier = modifier,
        onAddPinned = onAddPinned, onEditText = onEditText, onDismissFailure = store::clearPasteFailure,
        onRecognizeDocument = onRecognizeDocument,
        onTranslateText = onTranslateText,
        unpinnedTextTotal = unpinnedTotal, onLoadMore = { if (activeQuery == null) manager.loadMoreHistory() },
        onClearUnpinned = { images ->
            // Clearing means all unfixed history in the database, not only the pages read so far.
            manager.clearAll()
            store.removeImages(images.filterIsInstance<ClipboardCard.Image>().map { it.item.uri }.toSet())
        }, cardMaxLines = cardMaxLines, cardTextPercent = cardTextPercent, imageHeight = imageHeight, recentImageCount = recentImageCount,
        listLayout = listLayout,
        onListLayoutChange = { value ->
            listLayout = value
            prefs.edit().putBoolean(CLIPBOARD_LIST_LAYOUT_KEY, value).apply()
        },
        searchQuery = (liveQuery?.display ?: boardQuery).takeIf { it.isNotBlank() },
        searchPending = searchPending,
        onClearSearch = {
            manager.boardQuery.value = ""
            favoriteStore.setSearchInFavorites(false)
        }, searchChip = liveQuery == null,
        onOpenSearch = onOpenSearch?.let { open ->
            {
                favoriteStore.setSearchInFavorites(favoritesMode)
                open()
            }
        }, full = room.full, showControls = showControls,
        incognito = incognito && showControls,
        onIncognitoOff = { com.kingzcheung.xime.settings.SettingsPreferences.setIncognito(context, false) },
        screenshotAccess = screenshotsNeedAccess && showControls,
        onAllowScreenshots = { context.startActivity(Intent(context, ImageAccessActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
        onHideScreenshots = { store.enableRecentScreenshots(false) },
        closeAfterPaste = closeAfterPaste, onCloseAfterPasteChange = { value ->
            closeAfterPaste = value
            prefs.edit().putBoolean(CLIPBOARD_CLOSE_AFTER_PASTE_KEY, value).apply()
        },
        // Source changes must not reuse grid animation state from the text-only board.
        galleryPhotosEnabled = galleryPhotosEnabled,
        onOpenSettings = {
            context.startActivity(com.kingzcheung.xime.service.settingsActivityIntent(context,
                com.kingzcheung.xime.ui.settings.SettingsRoutes.ClipboardPanel))
        },
        onFormOpen = { _, _ -> },
        favoriteItems = shownFavorites,
        favoritePins = favoritePins,
        favoritesMode = favoritesMode,
        favoritesInitialTabKey = savedFavoritesTabKey,
        onFavoritesTabChange = { key -> prefs.edit().putString(FAVORITES_LAST_TAB_KEY, key).apply() },
        onToggleFavoritesMode = {
            val next = !favoritesMode
            favoritesMode = next
            onFavoritesModeChange?.invoke(next)
            if (boardQuery.isNotBlank()) favoriteStore.setSearchInFavorites(next)
        },
        onFavoritePinsChange = favoriteStore::setPinnedKeysAsync,
        onToggleFavoritePinKey = favoriteStore::togglePinnedKeyAsync,
        isFavorited = favoriteStore::isFavorited,
        onToggleFavorite = { card ->
            if (favoriteStore.isFavorited(card)) favoriteStore.removeMatchingAsync(card)
            else favoriteStore.addCardAsync(card)
        },
        onAddFavorite = onAddFavorite?.let { openFavForm ->
            { openFavForm(favoritesMode) }
        },
        onEditFavoriteText = onEditFavoriteText,
        onRemoveFavorites = favoriteStore::removeCardsAsync,
        onReorderFavorites = favoriteStore::reorderAsync,
        onImageLoadFailed = { uri ->
            if (favoritesMode) {
                scope.launch(kotlinx.coroutines.Dispatchers.IO) { favoriteStore.pruneUnavailable(uri) }
            } else {
                store.pruneUnavailable(uri)
            }
        },
        onHapticFeedback = onHapticFeedback)
}

/** Closes the keyboard this board is in (it runs inside the input method service). */
internal fun hideKeyboardFrom(context: Context) {
    generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
        .filterIsInstance<android.inputmethodservice.InputMethodService>().firstOrNull()?.requestHideSelf(0)
}

private val clipboardSearchKeyCache = android.util.LruCache<String, String>(512)

private fun cachedClipboardSearchKey(text: String): String {
    clipboardSearchKeyCache.get(text)?.let { return it }
    val computed = com.kingzcheung.xime.clipboard.ClipboardSearch.key(
        text,
        com.kingzcheung.xime.clipboard.AndroidPinyinInitials::initialOf,
    ).takeIf { it != com.kingzcheung.xime.clipboard.ClipboardSearch.EMPTY_KEY }.orEmpty()
    clipboardSearchKeyCache.put(text, computed)
    return computed
}

/** 同步过滤内存里的剪贴板记录，与 ClipboardDao.search SQL 保持严格一致的匹配和排序规则，避免同帧首筛与数据库结果跳变。 */
private fun filterClipboardItemsInMemory(
    items: List<ClipboardItem>,
    query: ClipboardLiveQuery,
): List<ClipboardItem> {
    if (query.isBlank) return items
    val needle = query.text.trim().lowercase()
    if (query.composing.isBlank()) {
        if (needle.isEmpty()) return items
        val asciiNeedle = needle.all { it in 'a'..'z' || it in '0'..'9' || it == ' ' }
        return items.filter { item ->
            if (item.sensitive) return@filter false
            if (item.text.contains(needle, ignoreCase = true)) return@filter true
            if (!asciiNeedle) return@filter false
            val recordKey = cachedClipboardSearchKey(item.text)
            recordKey.contains(needle)
        }.sortedWith(compareByDescending<ClipboardItem> { it.isPinned }.thenByDescending { it.timestamp })
    }
    val composingPart = com.kingzcheung.xime.clipboard.ClipboardSearch.composingInitials(
        query.composing,
        com.kingzcheung.xime.clipboard.AndroidPinyinInitials::initialOf,
    )
    val typedKey = cachedClipboardSearchKey(query.text).replace(" ", "")
    val combinedKey = (typedKey + composingPart).trim()
    val t9Key = if (query.t9) com.kingzcheung.xime.clipboard.ClipboardSearch.t9Digits(combinedKey) else ""
    return items.filter { item ->
        if (item.sensitive) return@filter false
        val recordKey = cachedClipboardSearchKey(item.text)
        if (query.t9) {
            t9Key.isNotEmpty() && com.kingzcheung.xime.clipboard.ClipboardSearch.t9Digits(recordKey).contains(t9Key)
        } else {
            combinedKey.isNotEmpty() && recordKey.contains(combinedKey, ignoreCase = true)
        }
    }.sortedWith(compareByDescending<ClipboardItem> { it.isPinned }.thenByDescending { it.timestamp })
}

/** Preference (board prefs) for how many lines a history card shows: 2, 4 or 8. */
internal const val CLIPBOARD_CARD_MAX_LINES_KEY = "card_max_lines"
internal const val FAVORITES_LAST_TAB_KEY = "favorites_last_tab"

/**
 * 多选时每一栏自己的全选（用户 11-11：圈圈放到分栏那里）：固定栏的全选只选固定的，下面那栏只选没固定的，
 * 互不影响。[fixed] 选哪一栏。
 */
internal fun clipboardSectionKeys(cards: List<ClipboardCard>, pins: Set<String>, fixed: Boolean): Set<String> =
    cards.filter { (it.key in pins) == fixed }.mapTo(mutableSetOf()) { it.key }

/** 点一栏的全选圈：这栏没全选上就补齐，已全选就只取消这一栏，另一栏选了的留着。 */
internal fun toggleClipboardSection(selected: Set<String>, section: Set<String>): Set<String> =
    if (section.isNotEmpty() && selected.containsAll(section)) selected - section else selected + section

internal fun clipboardCardMaxLines(stored: Int): Int = if (stored in CLIPBOARD_CARD_LINE_CHOICES) stored else 4

/** 剪贴板卡片字号（#497，默认 100 = 和现在一样）：给老人看的放大几档，只放大卡片里的字。 */
internal const val CLIPBOARD_CARD_TEXT_SIZE_KEY = "card_text_percent"
internal val CLIPBOARD_CARD_TEXT_SIZE_CHOICES = listOf(100, 115, 130, 150)

internal fun clipboardCardTextPercent(stored: Int): Int = if (stored in CLIPBOARD_CARD_TEXT_SIZE_CHOICES) stored else 100

/** 卡片显示行数能选的几档；1 行是 #300 要的像搜狗那样一条一行（默认仍是 4 行）。 */
internal val CLIPBOARD_CARD_LINE_CHOICES = listOf(1, 2, 4, 8)

/**
 * Preference (board prefs): close the clipboard after a text record is put into the text. On by
 * default, as before; off keeps the clipboard (or the search's matches) open to paste several.
 */
internal const val CLIPBOARD_CLOSE_AFTER_PASTE_KEY = "close_after_paste"

/**
 * 卡片上只画得下几行，交给 Text 的只取开头一段。整段长文（几万字的复制）每次排版都要量完整段，
 * 主线程一量几秒，按键排队超时（#536 ColorOS 17 ANR，栈在剪贴板瀑布流测量文字）。点了照样用完整内容。
 */
internal fun clipboardPreviewText(text: String, limit: Int = CLIPBOARD_PREVIEW_CHARS): String {
    if (text.isNotEmpty() && text.isBlank()) {
        return formatWhitespaceClipboardPreview(text)
    }
    val start = firstNonBlankLineStart(text)
    if (text.length - start <= limit) return if (start == 0) text else text.substring(start)
    val maxEnd = start + limit
    val end = if (Character.isHighSurrogate(text[maxEnd - 1])) maxEnd - 1 else maxEnd
    return text.substring(start, end) + "…"
}

/** 纯换行 / 纯空白主动保存记录的卡片可视标签，不改变点击粘贴时实际输出的原始内容。 */
internal fun formatWhitespaceClipboardPreview(text: String): String {
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
    val newlineCount = normalized.count { it == '\n' }
    val spaceCount = normalized.count { it != '\n' }
    return when {
        newlineCount > 0 && spaceCount == 0 ->
            if (newlineCount == 1) "↵ 换行" else "↵ 换行 ×$newlineCount"
        newlineCount == 0 && spaceCount > 0 ->
            if (spaceCount == 1) "␣ 空格" else "␣ 空白 ×$spaceCount"
        else -> "↵ 换行×$newlineCount ␣ 空白×$spaceCount"
    }
}

/** 跳过开头空白行（保留正文首行前导缩进与粘贴原文），O(前导空白行) 扫描零大串切分。 */
private fun firstNonBlankLineStart(text: String): Int {
    var lineStart = 0
    var lineHasNonSpace = false
    for (i in text.indices) {
        val c = text[i]
        if (c == '\n') {
            if (lineHasNonSpace) return lineStart
            lineStart = i + 1
            lineHasNonSpace = false
        } else if (c != '\r' && !c.isWhitespace()) {
            lineHasNonSpace = true
        }
    }
    return if (lineHasNonSpace) lineStart else 0
}

internal const val CLIPBOARD_PREVIEW_CHARS = 400

internal fun clipboardClosesAfterPaste(prefs: android.content.SharedPreferences): Boolean =
    prefs.getBoolean(CLIPBOARD_CLOSE_AFTER_PASTE_KEY, true)

internal fun clipboardClosesAfterPaste(context: Context): Boolean =
    clipboardClosesAfterPaste(context.getSharedPreferences("clipboard_board", Context.MODE_PRIVATE))

/** 「粘贴后移到最前」（#299）：点一条历史记录上屏后，这条排回最前面。默认开启。 */
internal const val CLIPBOARD_PASTE_TO_TOP_KEY = "paste_to_top"

internal fun clipboardMovesPastedToTop(context: Context): Boolean =
    context.getSharedPreferences("clipboard_board", Context.MODE_PRIVATE).getBoolean(CLIPBOARD_PASTE_TO_TOP_KEY, true)

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ClipboardBoardView(
    textItems: List<ClipboardItem>, images: List<ClipboardImage>, initialImages: Boolean, expanded: Boolean,
    pins: Set<String>, photoAccess: Boolean, failure: ImagePasteFailure?,
    onBack: () -> Unit, onQuickSend: () -> Unit, onSelectText: (String) -> Unit,
    onSelectImage: (ClipboardImage) -> Unit, onSplit: (String, Long) -> Unit, onAddQuick: (Long) -> Unit,
    onPinsChange: (Set<String>) -> Unit, onRemove: (List<ClipboardCard>) -> Unit,
    onPhotoAccess: () -> Unit, onPick: () -> Unit, onSystemPaste: () -> Unit,
    onShare: (ClipboardImage, String?) -> Unit, onPullRemote: (() -> Unit)?, modifier: Modifier = Modifier,
    onAddPinned: (() -> Unit)? = null, onEditText: ((Long, String, String) -> Unit)? = null,
    onDismissFailure: () -> Unit = {},
    onRecognizeDocument: (() -> Unit)? = null,
    /** 长按菜单的「翻译」；null 不显示。密码记录没有这一项。 */
    onTranslateText: ((String) -> Unit)? = null,
    /** Unfixed text records in the whole history; -1 when only [textItems] is known. */
    unpinnedTextTotal: Int = -1,
    onLoadMore: () -> Unit = {},
    /** Clears all unfixed history; receives the unfixed images to remove. Null deletes [textItems] only. */
    onClearUnpinned: ((List<ClipboardCard>) -> Unit)? = null,
    cardMaxLines: Int = 4,
    /** 记录卡片的字号，100 = 跟键盘一样（#497）。只放大卡片里的字，顶栏、分栏不变。 */
    cardTextPercent: Int = 100,
    imageHeight: ClipboardImageHeight = ClipboardImageHeight.STANDARD,
    /** 「全部」shows only this many of the newest unfixed pictures; 0 shows them all. */
    recentImageCount: Int = 0,
    /** 列表: one record per row, recent pictures in one sideways row; false is the 瀑布流平铺 of several columns. */
    listLayout: Boolean = false,
    /** Switches between 平铺 and 列表 from the button in the top row; null hides the button. */
    onListLayoutChange: ((Boolean) -> Unit)? = null,
    /** The search shown in the board, or null; its chip clears it. */
    searchQuery: String? = null,
    /** True while an already-submitted search query is awaiting its initial lookup result. */
    searchPending: Boolean = false,
    onClearSearch: () -> Unit = {},
    onOpenSearch: (() -> Unit)? = null,
    /** False while the keyboard search field above shows the query: no second copy of it here. */
    searchChip: Boolean = true,
    /** History has reached its capacity: new copies are not being saved. */
    full: Boolean = false,
    /** The manual incognito switch is on: new copies are not being saved; existing records still work. */
    incognito: Boolean = false,
    onIncognitoOff: () -> Unit = {},
    /** 最近截图开着但没有相册权限：「全部」「图片」顶上一行「允许」。 */
    screenshotAccess: Boolean = false,
    onAllowScreenshots: () -> Unit = {},
    onHideScreenshots: () -> Unit = {},
    /** False hides the category / actions row (a short search results area). */
    showControls: Boolean = true,
    /** The "close after paste" switch shown in the more menu; null hides it. */
    closeAfterPaste: Boolean? = null,
    onCloseAfterPasteChange: (Boolean) -> Unit = {},
    /** Tab key to open on instead of 全部 / 图片 (back from the add / edit form). */
    initialTabKey: String? = null,
    /** Opens Settings › 剪贴板面板 (the switches of this menu and the board's other settings); null hides it. */
    onOpenSettings: (() -> Unit)? = null,
    /** The add (true) or edit form is about to open from this tab. */
    onFormOpen: (ClipboardTab, Boolean) -> Unit = { _, _ -> },
    /** Whether recent gallery photos are included in the screenshot feed. */
    galleryPhotosEnabled: Boolean = false,
    favoriteItems: List<ClipboardCard> = emptyList(),
    favoritePins: Set<String> = emptySet(),
    favoritesMode: Boolean = false,
    favoritesInitialTabKey: String? = null,
    onFavoritesTabChange: ((String) -> Unit)? = null,
    onToggleFavoritesMode: (() -> Unit)? = null,
    onFavoritePinsChange: ((Set<String>) -> Unit)? = null,
    onToggleFavoritePinKey: ((String) -> Unit)? = null,
    isFavorited: (ClipboardCard) -> Boolean = { false },
    onToggleFavorite: ((ClipboardCard) -> Unit)? = null,
    onAddFavorite: (() -> Unit)? = null,
    onEditFavoriteText: ((Long, String, String, String) -> Unit)? = null,
    onRemoveFavorites: ((List<ClipboardCard>) -> Unit)? = null,
    onReorderFavorites: ((List<String>) -> Unit)? = null,
    onImageLoadFailed: ((String) -> Unit)? = null,
    onHapticFeedback: (() -> Unit)? = null,
) {
    val haptic: () -> Unit = { onHapticFeedback?.invoke() }
    val colors = MaterialTheme.colorScheme
    val appContext = LocalContext.current.applicationContext
    val boardPrefs = remember(appContext) { appContext.getSharedPreferences("clipboard_board", android.content.Context.MODE_PRIVATE) }
    var tabsTick by remember { mutableIntStateOf(0) }
    DisposableEffect(boardPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == com.kingzcheung.xime.clipboard.CLIPBOARD_TABS_ORDER_KEY ||
                key == com.kingzcheung.xime.clipboard.CLIPBOARD_HIDDEN_TABS_KEY ||
                key == null
            ) {
                tabsTick++
            }
        }
        boardPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { boardPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val tabs = remember(boardPrefs, tabsTick) { clipboardTabs(boardPrefs) }
    var chosenClipboardTab by remember(initialImages, tabs) { mutableStateOf<ClipboardTab>(
        tabs.firstOrNull { it.key == initialTabKey }
            ?: tabs.resolve(ClipboardTab.Category(if (initialImages) ClipboardFilter.IMAGE else ClipboardFilter.ALL))) }
    var chosenFavoritesTab by remember(favoritesInitialTabKey, tabs) { mutableStateOf<ClipboardTab>(
        tabs.firstOrNull { it.key == favoritesInitialTabKey }
            ?: tabs.resolve(ClipboardTab.Category(ClipboardFilter.ALL))) }
    val tab = tabs.resolve(if (favoritesMode) chosenFavoritesTab else chosenClipboardTab)
    var menu by remember { mutableStateOf(false) }
    var moreAnchor by remember { mutableStateOf(ClipboardMenuAnchor()) }
    var deleteAnchor by remember { mutableStateOf(ClipboardMenuAnchor()) }
    val boardCoordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val recordsCoordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val moreBounds = remember { arrayOf(Rect.Zero) }
    val deleteBounds = remember { arrayOf(Rect.Zero) }
    // Each record's drawn bounds, so the long-press highlight is exactly the card (grid cell offsets
    // leave out the grid's content padding).
    val cardBounds = remember { mutableMapOf<String, Rect>() }
    // Deleted records leave at once. Unpinning them first would move a pin into recent history before
    // the delete lands, and the grid would scroll after it.
    var removing by remember { mutableStateOf(emptySet<String>()) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var selecting by remember { mutableStateOf(false) }
    // Kept passwords the user chose to see (#95); hidden again when the board closes.
    var revealed by remember { mutableStateOf(emptySet<String>()) }
    var pinsExpanded by remember(initialImages) { mutableStateOf(false) }
    var itemMenu by remember { mutableStateOf<ClipboardItemMenuAnchor?>(null) }
    // Physical-keyboard focus inside an open record menu or confirmation, and its entries.
    var menuFocus by remember { mutableStateOf(0) }
    val keyboardMenuEntries = remember { arrayOf<List<com.kingzcheung.xime.ui.common.CompactActionMenuEntry>>(emptyList()) }
    var deleting by remember { mutableStateOf<List<ClipboardCard>?>(null) }
    // True while the delete confirmation is the "clear all unfixed" one.
    var clearingAll by remember { mutableStateOf(false) }
    var clearingCategoryLabel by remember { mutableStateOf<String?>(null) }
    var lastItemMenuWidthPx by remember { mutableStateOf<Float?>(null) }
    var deleteMenuWidthPx by remember { mutableStateOf<Float?>(null) }
    // 常用语拖动排序编辑态（交互与悬浮预览参考工具栏卡片 InlineQuickActionEditor）。
    var reorderingFavorites by remember { mutableStateOf(false) }
    var favoriteOrderDraft by remember { mutableStateOf<List<String>>(emptyList()) }
    var draggingFavoriteKey by remember { mutableStateOf<String?>(null) }
    var draggingFavoriteCard by remember { mutableStateOf<ClipboardCard?>(null) }
    var draggingFavoriteFixed by remember { mutableStateOf(false) }
    var dragPointerRoot by remember { mutableStateOf(Offset.Zero) }
    var dragGrabOffset by remember { mutableStateOf(Offset.Zero) }
    var dragCardSize by remember { mutableStateOf(Size.Zero) }
    var dragLastHover by remember { mutableStateOf<String?>(null) }
    fun clearFavoriteDrag() {
        draggingFavoriteKey = null
        draggingFavoriteCard = null
        draggingFavoriteFixed = false
        dragCardSize = Size.Zero
        dragLastHover = null
    }
    fun exitFavoriteReorder() {
        reorderingFavorites = false
        favoriteOrderDraft = emptyList()
        clearFavoriteDrag()
    }
    LaunchedEffect(favoritesMode, searchQuery) {
        if (!favoritesMode || searchQuery != null) exitFavoriteReorder()
    }
    val activePins = if (favoritesMode) favoritePins else pins
    val activeOnPinsChange: (Set<String>) -> Unit = if (favoritesMode) {
        { updated -> onFavoritePinsChange?.invoke(updated) }
    } else onPinsChange
    // 仅加工当前显示的标签页，避免打开普通剪贴板时同步处理整套收藏列表（或反之）。
    val all = if (favoritesMode) {
        remember(favoriteItems, favoritePins, removing, reorderingFavorites, favoriteOrderDraft) {
            val base = favoriteItems.filterNot { it.key in removing }
            val ordered = if (reorderingFavorites && favoriteOrderDraft.isNotEmpty()) {
                val byKey = base.associateBy { it.key }
                val seen = hashSetOf<String>()
                buildList(base.size) {
                    favoriteOrderDraft.forEach { key ->
                        byKey[key]?.let { if (seen.add(key)) add(it) }
                    }
                    base.forEach { if (seen.add(it.key)) add(it) }
                }
            } else {
                base
            }
            // Kotlin sortedByDescending 为稳定排序：置顶在前，同时严格保留用户拖动排序后的相对顺序。
            ordered.sortedByDescending { it.key in favoritePins }
        }
    } else {
        remember(textItems, images, pins, removing) {
            clipboardCards(textItems, images, ClipboardFilter.ALL, pins).filterNot { it.key in removing }
        }
    }
    val favoritesAll = if (favoritesMode) all else emptyList()
    LaunchedEffect(textItems, images, favoriteItems, favoritesMode) {
        if (removing.isNotEmpty()) {
            val pool = if (favoritesMode) favoriteItems else clipboardCards(textItems, images, ClipboardFilter.ALL, pins)
            removing = removing.intersect(pool.mapTo(mutableSetOf()) { it.key })
        }
    }
    val cards = remember(all, tab, activePins, recentImageCount, favoritesMode) {
        val currentFilter = (tab as? ClipboardTab.Category)?.filter ?: ClipboardFilter.ALL
        all.filter { clipboardMatches(it, currentFilter) }.let { shown ->
            if (!favoritesMode && currentFilter == ClipboardFilter.ALL) withRecentImageCount(shown, activePins, recentImageCount)
            else shown
        }
    }
    val keyboard = LocalClipboardKeyboardNavigation.current
    var focusedKey by remember(keyboard?.active, tab.key, favoritesMode) { mutableStateOf<String?>(null) }
    // Switching categories or photo feeds must discard outgoing lazy item animations.
    // Keep the grid alive for ordinary history updates and in-category pin folding.
    val gridState = key(tab.key, searchQuery, listLayout, photoAccess, galleryPhotosEnabled, favoritesMode) {
        rememberLazyStaggeredGridState()
    }
    // Near the end of what is loaded, read the next page of older history (again after each page
    // arrives, so a sparse category keeps filling until the whole history is read).
    val nearEnd by remember(gridState) { derivedStateOf {
        val info = gridState.layoutInfo
        info.totalItemsCount > 0 && (info.visibleItemsInfo.lastOrNull()?.index ?: -1) >= info.totalItemsCount - 30
    } }
    LaunchedEffect(gridState, nearEnd, textItems.size) { if (nearEnd) onLoadMore() }
    val scope = rememberCoroutineScope()
    fun menuPosition(anchorInRoot: Rect, preferSide: Boolean): ClipboardMenuAnchor {
        val boardOrigin = boardCoordinates[0]?.boundsInRoot()?.topLeft ?: Offset.Zero
        val records = recordsCoordinates[0]?.boundsInRoot() ?: Rect.Zero
        val visible = gridState.layoutInfo.visibleItemsInfo.mapNotNull { cell ->
            if (all.none { it.key == cell.key }) return@mapNotNull null
            val rect = Rect(records.left + cell.offset.x, records.top + cell.offset.y,
                records.left + cell.offset.x + cell.size.width, records.top + cell.offset.y + cell.size.height)
                .intersect(records)
            rect.takeIf { it.width > 0 && it.height > 0 }?.translate(-boardOrigin)
        }
        return ClipboardMenuAnchor(anchorInRoot.translate(-boardOrigin), visible, preferSide)
    }
    LaunchedEffect(tab.key) { gridState.scrollToItem(0) }
    fun changePinsExpansion(value: Boolean) {
        scope.launch {
            // Reset the scroll anchor before changing the keyed rows. A scrollToItem
            // after removal would reset the lazy item animator and discard fade-out.
            if (gridState.firstVisibleItemIndex != 0 || gridState.firstVisibleItemScrollOffset != 0) {
                gridState.scrollToItem(0)
            }
            pinsExpanded = value
        }
    }
    LaunchedEffect(cards) {
        selected = selected.intersect(cards.mapTo(mutableSetOf()) { it.key })
    }
    LaunchedEffect(all, tab.key, pinsExpanded, failure, favoritesMode) {
        // Anchors capture the visible grid at opening time. A background copy/update
        // can move a surviving record too; do not keep an obsolete source rectangle.
        menu = false; itemMenu = null; deleting = null
    }
    val addPinned = onAddPinned?.let { add -> { onFormOpen(tab, true); add() } }
    val editText = onEditText?.let { edit -> { id: Long, text: String, code: String -> onFormOpen(tab, false); edit(id, text, code) } }
    val editFavoriteText: ((Long, String, String, String) -> Unit)? =
        onEditFavoriteText ?: editText?.let { edit -> { id, text, code, _ -> edit(id, text, code) } }
    DisposableEffect(keyboard) { onDispose { keyboard?.attach(null) } }
    val showRightRail = showControls && searchChip && searchQuery == null
    val keySpacing = com.kingzcheung.xime.settings.KeysConfigHelper.getKeyboardKeyConfig().spacingFor("qwerty")
    val clipboardMetricsHeightDp = LocalClipboardCollapsedBoardHeightDp.current
        ?: LocalClipboardPanelExpansion.current?.let { (it.collapsedHeight - 44f).coerceAtLeast(1f) }
    Box(modifier.fillMaxSize().keyboardPanelBackground(colors.surface).testTag("clipboard-board")
        .onGloballyPositioned { boardCoordinates[0] = it }) {
        KeyboardKeySpacingScope(
            Modifier.fillMaxSize(),
            policy = KeyVisualPolicy.Qwerty,
            allowShrink = false,
            applyGutter = showRightRail,
            growthSpacing = keySpacing,
            metricsHeightDp = clipboardMetricsHeightDp,
        ) { bodyModifier ->
        CompositionLocalProvider(
            LocalKeyVisualPadding provides PaddingValues(
                horizontal = keySpacing.first?.dp ?: 2.dp,
                vertical = keySpacing.second?.dp ?: 2.dp,
            ),
        ) {
        BoxWithConstraints(
            bodyModifier
                .fillMaxSize()
                .padding(bottom = if (showRightRail) KeyboardGridBottomMargin else 0.dp)
        ) {
        val menuDensity = LocalDensity.current
        val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
        val keyPadding = scaledKeyVisualPadding()
        val keyTop = keyPadding.calculateTopPadding()
        val keyBottom = keyPadding.calculateBottomPadding()
        val keyStart = keyPadding.calculateStartPadding(layoutDirection)
        val keyEnd = keyPadding.calculateEndPadding(layoutDirection)
        LaunchedEffect(constraints.maxWidth, constraints.maxHeight, menuDensity.density, menuDensity.fontScale) {
            // The source rectangles are opening-time snapshots. Resizing must not reuse stale anchors.
            menu = false; itemMenu = null; deleting = null
        }
        val panelExpansion = LocalClipboardPanelExpansion.current
        val isPanelExpanded = panelExpansion != null && panelExpansion.height > panelExpansion.collapsedHeight + 1f
        var measuredCollapsedHeight by remember { mutableFloatStateOf(0f) }
        if (!isPanelExpanded && maxHeight.value > 0f) {
            measuredCollapsedHeight = maxHeight.value
        }
        val expectedCollapsedBoardHeightDp = LocalClipboardCollapsedBoardHeightDp.current?.let { raw ->
            (raw - if (showRightRail) KeyboardGridBottomMargin.value else 0f).coerceAtLeast(1f)
        }
        val baseBoardHeightDp = resolveClipboardBaseBoardHeightDp(
            measuredHeightDp = maxHeight.value,
            measuredCollapsedHeightDp = measuredCollapsedHeight,
            expectedCollapsedBoardHeightDp = expectedCollapsedBoardHeightDp,
        )
        val railGridHeightDp = (baseBoardHeightDp * 0.75f).coerceAtLeast(1f)
        val railColumns = symbolGridGeometry(maxWidth.value, railGridHeightDp).columns
        val leftWeight = (railColumns - 1).toFloat().coerceAtLeast(1f)
        val contentWidthDp = if (showRightRail) maxWidth.value * leftWeight / railColumns else maxWidth.value
        val list = remember(cards, listLayout) { clipboardListLayout(listLayout, cards) }
        val columns = if (list) 1 else clipboardColumnCount(contentWidthDp)
        val compactControls = contentWidthDp / LocalDensity.current.fontScale < 360f
        val content = remember(cards, activePins, columns, pinsExpanded) {
            clipboardBoardContent(cards, activePins, columns, pinsExpanded)
        }
        val pinsActuallyExpanded = pinsExpanded && content.pinsCollapsible
        // 列表: recent pictures share one sideways row (user 11-14).
        val strip = remember(content, list) { if (list) clipboardImageStrip(content.recent) else null }
        val visibleCards = remember(content, strip) { if (strip == null) content.visible else content.pinned + strip.ordered }
        fun inStrip(key: String?) = strip?.images?.any { it.key == key } == true
        /** The grid cell showing [key]: its own, or the picture row for a picture in it. */
        fun visibleCell(key: String) = gridState.layoutInfo.visibleItemsInfo.firstOrNull {
            it.key == key || (inStrip(key) && it.key == CLIPBOARD_IMAGE_STRIP_KEY)
        }
        val focused = focusedKey?.takeIf { key -> visibleCards.any { it.key == key } }
            ?: visibleCards.firstOrNull()?.key
        val showScreenshotAccess = !favoritesMode && screenshotAccess && searchQuery == null &&
            (tab as? ClipboardTab.Category)?.filter.let { it == ClipboardFilter.ALL || it == ClipboardFilter.IMAGE }
        val gridKeys = remember(content, strip, failure != null, full, incognito, showScreenshotAccess, selecting) {
            buildList {
                if (incognito) add("incognito")
                if (full) add("full")
                if (failure != null) add("failure")
                if (showScreenshotAccess) add("screenshot-access")
                if (selecting && content.pinned.isNotEmpty()) add("select-fixed")
                addAll(content.pinned.map { it.key })
                if (content.pinned.isNotEmpty() && content.recent.isNotEmpty()) add("pins-end")
                if (selecting && content.recent.isNotEmpty()) add("select-recent")
                if (strip == null) addAll(content.recent.map { it.key })
                else {
                    addAll(strip.before.map { it.key })
                    if (strip.images.isNotEmpty()) add(CLIPBOARD_IMAGE_STRIP_KEY)
                    addAll(strip.after.map { it.key })
                }
            }
        }
        LaunchedEffect(focused, keyboard?.active, gridKeys) {
            if (keyboard?.active == true) {
                val index = gridKeys.indexOf(if (inStrip(focused)) CLIPBOARD_IMAGE_STRIP_KEY else focused)
                val visible = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == gridKeys.getOrNull(index) }
                if (index >= 0 && (visible == null || visible.offset.y < gridState.layoutInfo.viewportStartOffset ||
                    visible.offset.y + visible.size.height > gridState.layoutInfo.viewportEndOffset)) gridState.scrollToItem(index)
            }
        }
        fun openItemMenu(card: ClipboardCard, oneLine: Boolean) {
            val cell = visibleCell(card.key) ?: return
            val region = recordsCoordinates[0]?.boundsInRoot() ?: return
            val bounds = (cardBounds[card.key] ?: Rect(region.left + cell.offset.x, region.top + cell.offset.y,
                region.left + cell.offset.x + cell.size.width, region.top + cell.offset.y + cell.size.height))
                .intersect(region)
            menuFocus = 0
            itemMenu = ClipboardItemMenuAnchor(card, menuPosition(bounds, true).copy(corner = clipboardCardCorner(oneLine)))
        }
        SideEffect {
            keyboard?.attach { action ->
                val focusedCard = visibleCards.firstOrNull { it.key == (focusedKey?.takeIf { key -> key in gridKeys } ?: focused) }
                // Physical keys: Space opens the record menu, arrows move inside it, Enter runs the
                // highlighted action, Delete asks to delete the record, Esc closes the menu first.
                val openMenu = itemMenu
                if (openMenu != null || deleting != null) {
                    val entries = keyboardMenuEntries[0]
                    when (action) {
                        ClipboardNavigation.UP, ClipboardNavigation.LEFT ->
                            menuFocus = (menuFocus - 1).coerceAtLeast(0)
                        ClipboardNavigation.DOWN, ClipboardNavigation.RIGHT ->
                            menuFocus = (menuFocus + 1).coerceAtMost((entries.size - 1).coerceAtLeast(0))
                        ClipboardNavigation.CONFIRM -> entries.getOrNull(menuFocus)?.takeIf { it.enabled }?.let { entry ->
                            itemMenu = null; deleting = null; menuFocus = 0; entry.onClick()
                        }
                        ClipboardNavigation.CANCEL -> { itemMenu = null; deleting = null }
                        else -> Unit
                    }
                    return@attach true
                }
                if (menu && action == ClipboardNavigation.CANCEL) { menu = false; return@attach true }
                if (!menu && !selecting && action == ClipboardNavigation.MENU) {
                    focusedCard?.let { card -> openItemMenu(card, content.pinned.any { it.key == card.key }) }
                    return@attach true
                }
                if (!menu && !selecting && action == ClipboardNavigation.DELETE) {
                    focusedCard?.let { card ->
                        val cell = visibleCell(card.key)
                        val region = recordsCoordinates[0]?.boundsInRoot()
                        if (cell != null && region != null) {
                            deleteAnchor = menuPosition(Rect(region.left + cell.offset.x, region.top + cell.offset.y,
                                region.left + cell.offset.x + cell.size.width, region.top + cell.offset.y + cell.size.height)
                                .intersect(region), true)
                            menuFocus = 0
                            clearingAll = false
                            clearingCategoryLabel = null
                            deleteMenuWidthPx = null
                            deleting = listOf(card)
                        }
                    }
                    return@attach true
                }
                if (!menu && !selecting && itemMenu == null && deleting == null) {
                    if (action == ClipboardNavigation.CONFIRM) {
                        visibleCards.firstOrNull { it.key == (focusedKey?.takeIf { key -> key in gridKeys } ?: focused) }?.let { card ->
                            when (card) {
                                is ClipboardCard.Text -> onSelectText(card.item.text)
                                is ClipboardCard.Image -> onSelectImage(card.item)
                            }
                            keyboard.close()
                        }
                    } else {
                        focusedKey = nextClipboardKey(visibleCards.map { it.key }, focusedKey?.takeIf { it in gridKeys } ?: focused, action, columns,
                            gridState.layoutInfo.visibleItemsInfo.map { ClipboardCell(it.key.toString(),
                                it.offset.x, it.offset.y, it.size.width, it.size.height) })
                    }
                }
                false
            }
        }

        Row(Modifier.fillMaxSize()) {
        Column(Modifier.then(if (showRightRail) Modifier.weight(leftWeight) else Modifier.fillMaxWidth()).fillMaxHeight()) {
            if (showControls) Row(Modifier.fillMaxWidth().clipboardPanelExpandGesture()
                .testTag("clipboard-controls").padding(
                    start = if (showRightRail) keyStart else 6.dp,
                    end = if (showRightRail) keyEnd else 6.dp,
                    top = if (showRightRail) keyTop else 2.dp,
                    bottom = 2.dp,
                ),
                verticalAlignment = Alignment.CenterVertically) {
                if (reorderingFavorites) {
                    Icon(Icons.Default.SwapVert, null, Modifier.size(16.dp), tint = colors.primary)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "拖动卡片调整常用语顺序",
                        color = colors.onSurface,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).testTag("clipboard-reorder-hint"),
                    )
                } else if (selecting) {
                    CompactClipboardAction(Icons.Default.Close, "退出多选", {
                        haptic()
                        selecting = false
                        selected = emptySet()
                    }, "clipboard-exit-selection")
                    // 全选圈挪到每一栏的分栏处（下面的 select-fixed / select-recent），「已选」靠后放（用户 11-11）。
                    Spacer(Modifier.weight(1f))
                    Text("已选 ${selected.size}", color = colors.onSurface,
                        fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp)
                            .testTag("clipboard-selected-count"))
                    val unpin = selected.isNotEmpty() && selected.all { it in activePins }
                    if (!favoritesMode || onFavoritePinsChange != null) {
                        CompactClipboardAction(if (unpin) Icons.Default.LockOpen else Icons.Default.PushPin,
                            if (unpin) "取消固定所选" else "固定所选", {
                            haptic()
                            activeOnPinsChange(if (unpin) activePins - selected else activePins + selected)
                            selecting = false
                            selected = emptySet()
                        }, "clipboard-pin", enabled = selected.isNotEmpty(),
                            label = if (compactControls) null else if (unpin) "取消固定" else "固定")
                    }
                    CompactClipboardAction(Icons.Default.DeleteOutline, "删除所选",
                        {
                            haptic()
                            deleteAnchor = menuPosition(deleteBounds[0], false)
                            clearingAll = false
                            clearingCategoryLabel = null
                            deleteMenuWidthPx = null
                            deleting = cards.filter { it.key in selected }
                        }, "clipboard-delete",
                        enabled = selected.isNotEmpty(), label = if (compactControls) null else "删除",
                        modifier = Modifier.onGloballyPositioned { deleteBounds[0] = it.boundsInRoot() })
                } else {
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        searchQuery?.takeIf { searchChip }?.let { query ->
                            CompactClipboardSearchChip(query, { haptic(); onClearSearch() },
                                Modifier.testTag("clipboard-search-chip"))
                        }
                        tabs.forEach { item ->
                            CompactClipboardFilter(item.label, tab.key == item.key, {
                                haptic()
                                if (favoritesMode) {
                                    chosenFavoritesTab = item
                                    onFavoritesTabChange?.invoke(item.key)
                                } else {
                                    chosenClipboardTab = item
                                }
                            }, Modifier.testTag("clipboard-filter:${item.key}"))
                        }
                    }
                    onOpenSearch?.let {
                        CompactClipboardAction(Icons.Default.Search, if (favoritesMode) "搜索常用语" else "搜索剪贴板", { haptic(); it() }, "clipboard-search")
                    }
                }
            }
            val currentVisibleCards by rememberUpdatedState(visibleCards)
            val currentActivePins by rememberUpdatedState(activePins)
            fun reorderFavoriteAt(pointInRoot: Offset) {
                val source = draggingFavoriteKey ?: return
                val sourceFixed = draggingFavoriteFixed
                val visibleKeySet = currentVisibleCards.mapTo(hashSetOf()) { it.key }
                val candidates = cardBounds.entries.filter { (key, _) ->
                    key in visibleKeySet && (key in currentActivePins) == sourceFixed
                }
                val target = candidates.firstOrNull { (_, rect) -> rect.contains(pointInRoot) }?.key
                    ?: candidates.filter { (_, rect) ->
                        rect.inflate(minOf(rect.width, rect.height) * 0.25f).contains(pointInRoot)
                    }.minByOrNull { (_, rect) -> (rect.center - pointInRoot).getDistanceSquared() }?.key
                if (target == null || target == source) {
                    if (target == source) dragLastHover = null
                    return
                }
                if (target == dragLastHover) return
                val currentOrder = favoriteOrderDraft.ifEmpty { favoritesAll.map { it.key } }
                val from = currentOrder.indexOf(source)
                val to = currentOrder.indexOf(target)
                if (from >= 0 && to >= 0 && from != to) {
                    dragLastHover = target
                    favoriteOrderDraft = currentOrder.toMutableList().apply { add(to, removeAt(from)) }
                    haptic()
                }
            }
            val autoScrollEdgePx = with(LocalDensity.current) { 30.dp.toPx() }
            LaunchedEffect(reorderingFavorites, draggingFavoriteKey) {
                while (reorderingFavorites && draggingFavoriteKey != null) {
                    val region = recordsCoordinates[0]?.takeIf { it.isAttached }?.boundsInRoot()
                    if (region != null) {
                        val delta = when {
                            dragPointerRoot.y < region.top + autoScrollEdgePx -> -12f
                            dragPointerRoot.y > region.bottom - autoScrollEdgePx -> 12f
                            else -> 0f
                        }
                        if (delta != 0f && gridState.scrollBy(delta) != 0f) {
                            withFrameNanos { }
                            reorderFavoriteAt(dragPointerRoot)
                        }
                    }
                    delay(24L)
                }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()
                .padding(bottom = if (showRightRail) keyBottom else 0.dp)
                .testTag("clipboard-records-region")
                .onGloballyPositioned { recordsCoordinates[0] = it }
                .pointerInput(reorderingFavorites) {
                    if (!reorderingFavorites) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val region = recordsCoordinates[0]?.takeIf { it.isAttached }?.boundsInRoot() ?: return@awaitEachGesture
                        val startRoot = region.topLeft + down.position
                        val hit = cardBounds.entries.firstOrNull { (key, rect) ->
                            rect.contains(startRoot) && currentVisibleCards.any { it.key == key }
                        } ?: return@awaitEachGesture
                        val hitCard = currentVisibleCards.firstOrNull { it.key == hit.key } ?: return@awaitEachGesture
                        val scrollable = gridState.canScrollForward || gridState.canScrollBackward
                        var started = false
                        fun beginDrag(currentRoot: Offset) {
                            if (started) return
                            started = true
                            val rect = cardBounds[hit.key] ?: hit.value
                            draggingFavoriteKey = hit.key
                            draggingFavoriteCard = hitCard
                            draggingFavoriteFixed = hit.key in currentActivePins
                            dragCardSize = rect.size
                            dragGrabOffset = currentRoot - rect.topLeft
                            dragPointerRoot = currentRoot
                            dragLastHover = null
                            haptic()
                        }
                        val holdTimer = if (scrollable) {
                            scope.launch {
                                delay(160L)
                                beginDrag(startRoot)
                            }
                        } else null
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                val currentRoot = (recordsCoordinates[0]?.takeIf { it.isAttached }?.boundsInRoot()?.topLeft
                                    ?: region.topLeft) + change.position
                                if (!started) {
                                    if (!change.pressed) break
                                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                        if (scrollable) {
                                            // 列表可滚且未到短按阈值：放行给网格做上下滚动
                                            break
                                        } else {
                                            beginDrag(currentRoot)
                                        }
                                    }
                                }
                                if (started) {
                                    change.consume()
                                    dragPointerRoot = currentRoot
                                    reorderFavoriteAt(currentRoot)
                                    if (!change.pressed) break
                                }
                            }
                        } finally {
                            holdTimer?.cancel()
                            if (started) clearFavoriteDrag()
                        }
                    }
                }
                .clipboardPanelCollapseGesture(!reorderingFavorites && !selecting && !menu && itemMenu == null && deleting == null) {
                    !gridState.canScrollBackward
                }
                .clipboardCategorySwipe(!reorderingFavorites && !selecting && !menu && itemMenu == null && deleting == null) { delta ->
                    val next = tabs.afterSwipe(tab, delta)
                    if (favoritesMode) {
                        chosenFavoritesTab = next
                        onFavoritesTabChange?.invoke(next.key)
                    } else {
                        chosenClipboardTab = next
                    }
                }) {
                val expansion = LocalClipboardPanelExpansion.current
                val density = LocalDensity.current
                // Expanding exposes more records, not taller cards. Use the normal keyboard's
                // records area even at the expanded endpoint, so releasing cannot reflow the grid.
                val chromeHeight = remember(expansion, maxWidth, density.fontScale) {
                    expansion?.let { kotlin.math.round(it.height) - maxHeight.value } ?: 0f
                }
                val stableRecordsHeight = expansion?.let { (it.collapsedHeight - chromeHeight).coerceAtLeast(0f) }
                    ?: maxHeight.value
                val pinnedHeight = clipboardPinnedPreviewHeight(stableRecordsHeight).dp
                // The list layout's picture row: every picture the same small square, the row scrolls sideways.
                val stripHeight = pinnedHeight.coerceAtLeast(ClipboardImageMinHeight.dp)
                @Composable
                fun RecordCard(card: ClipboardCard, fixedRecords: Boolean, previewHeight: Dp?, modifier: Modifier) {
                    val chosen = card.key in selected
                    val cardDensity = if (cardTextPercent == 100) density
                        else androidx.compose.ui.unit.Density(density.density, density.fontScale * cardTextPercent / 100f)
                    androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides cardDensity) {
                    ClipboardRecordCard(card = card, pinned = card.key in activePins, chosen = chosen, maxLines = cardMaxLines,
                        masked = !favoritesMode && card is ClipboardCard.Text && card.item.sensitive && card.key !in revealed,
                        selecting = selecting, keyboardFocused = keyboard?.active == true && card.key == focused,
                        reordering = reorderingFavorites,
                        previewHeight = previewHeight,
                        imageHeight = imageHeight, recordsHeightDp = stableRecordsHeight,
                        onImageLoadFailed = onImageLoadFailed,
                        modifier = modifier
                            .onGloballyPositioned { cardBounds[card.key] = it.boundsInRoot() }
                            .graphicsLayer { alpha = if (reorderingFavorites && draggingFavoriteKey == card.key) 0f else 1f },
                        onClick = {
                            if (reorderingFavorites) return@ClipboardRecordCard
                            focusedKey = card.key
                            if (selecting) {
                                haptic()
                                selected = if (chosen) selected - card.key else selected + card.key
                            } else when (card) {
                                is ClipboardCard.Text -> onSelectText(card.item.text)
                                is ClipboardCard.Image -> onSelectImage(card.item)
                            }
                        }, onLongClick = {
                            if (reorderingFavorites) return@ClipboardRecordCard
                            haptic()
                            if (selecting) {
                                selected = if (chosen) selected - card.key else selected + card.key
                            } else openItemMenu(card, fixedRecords)
                        })
                    }
                }
                // A different category, column count, or photo feed must own a different lazy composition.
                // Merely clearing records does not immediately clear fade-out item layers.
                val clipboardScrollHintTouch = rememberScrollHintTouchState()
                key(tab.key, searchQuery, listLayout, columns, photoAccess, galleryPhotosEnabled, favoritesMode) {
                    LazyVerticalStaggeredGrid(
                        StaggeredGridCells.Fixed(columns),
                        Modifier
                            .fillMaxSize()
                            .observeScrollHintTouch(clipboardScrollHintTouch)
                            .drawWithContent {
                                val dropPx = panelExpansion?.let { it.visualDropDp * density.density } ?: 0f
                                if (dropPx > 0.5f) {
                                    // 与外层 8dp KeyboardGridBottomMargin 和右侧 4 按钮底边对齐，拖动期间保留留白上方同款遮挡条。
                                    clipRect(bottom = (size.height - dropPx).coerceAtLeast(0f)) {
                                        this@drawWithContent.drawContent()
                                    }
                                } else {
                                    drawContent()
                                }
                            }
                            .testTag("clipboard-records"),
                    state = gridState,
                    contentPadding = if (showRightRail) PaddingValues(start = keyStart, end = keyEnd, top = 4.dp, bottom = 0.dp)
                        else PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalItemSpacing = 6.dp) {
                    if (!favoritesMode && incognito) item(key = "incognito", span = StaggeredGridItemSpan.FullLine) {
                        ClipboardIncognitoNotice(onIncognitoOff)
                    }
                    if (!favoritesMode && full) item(key = "full", span = StaggeredGridItemSpan.FullLine) {
                        Text("固定记录占满了剪贴板，新复制的内容存不下。删掉一些后恢复。",
                            Modifier.padding(horizontal = 4.dp, vertical = 6.dp).testTag("clipboard-full"),
                            color = colors.error, fontSize = 13.sp)
                    }
                    if (!favoritesMode && failure != null) item(key = "failure", span = StaggeredGridItemSpan.FullLine) {
                        ClipboardImageFailureNotice(failure, onSystemPaste, onShare, onDismissFailure)
                    }
                    if (showScreenshotAccess) item(key = "screenshot-access", span = StaggeredGridItemSpan.FullLine) {
                        ClipboardScreenshotAccessNotice(onAllowScreenshots, onHideScreenshots)
                    }
                    if (cards.isEmpty() && !searchPending) item(span = StaggeredGridItemSpan.FullLine) {
                        val filterLabel = (tab as? ClipboardTab.Category)?.filter ?: ClipboardFilter.ALL
                        Text(when {
                            searchQuery != null -> "没有找到「$searchQuery」"
                            favoritesMode -> "暂无${if (filterLabel == ClipboardFilter.ALL) "常用语" else "常用语中的${filterLabel.label}"}。长按剪贴板记录选「加入常用语」，或点右上角菜单「新增常用语」。"
                            else -> "暂无${if (filterLabel == ClipboardFilter.ALL) "剪贴板记录" else filterLabel.label}，复制后会显示在这里。"
                        },
                            Modifier.padding(vertical = 24.dp), color = colors.onSurfaceVariant, fontSize = 14.sp)
                    }
                    fun LazyStaggeredGridScope.records(records: List<ClipboardCard>, fixedRecords: Boolean) {
                        items(records, key = { it.key }) { card ->
                            RecordCard(card, fixedRecords,
                                // Pins are one line; a recent picture follows 「图片高度」 (user 11-09), never
                                // taller than part of the board, so a tall screenshot does not fill it.
                                previewHeight = if (fixedRecords) ClipboardPinnedRowHeight
                                    else if (card is ClipboardCard.Image && imageHeight == ClipboardImageHeight.LOW) pinnedHeight
                                    else null,
                                // 仅常用语手动拖动排序时保留位移动画；收起/展开固定栏时下方卡片直接落位，不做上移对齐动画。
                                modifier = if (reorderingFavorites) {
                                    Modifier.animateItem(
                                        fadeInSpec = null,
                                        placementSpec = tween(180, easing = FastOutSlowInEasing),
                                        fadeOutSpec = null,
                                    )
                                } else {
                                    Modifier
                                })
                        }
                    }
                    // 多选时每一栏前面一行自己的全选圈（用户 11-11）。
                    fun LazyStaggeredGridScope.sectionSelectAll(fixed: Boolean) {
                        item(key = if (fixed) "select-fixed" else "select-recent", span = StaggeredGridItemSpan.FullLine) {
                            val section = clipboardSectionKeys(cards, activePins, fixed)
                            val all = section.isNotEmpty() && selected.containsAll(section)
                            ClipboardSectionSelectAll(
                                label = when {
                                    fixed -> "全选固定"
                                    content.pinned.isEmpty() -> "全选"
                                    else -> "全选未固定"
                                } + " ${section.size}",
                                all = all, tag = if (fixed) "clipboard-select-fixed" else "clipboard-select-recent",
                                modifier = Modifier) {
                                haptic()
                                selected = toggleClipboardSection(selected, section)
                                // Folded pins: show what was selected before it can be deleted.
                                if (fixed && !all && content.pinsCollapsible) changePinsExpansion(true)
                            }
                        }
                    }
                    if (selecting && content.pinned.isNotEmpty()) sectionSelectAll(fixed = true)
                    records(content.pinned, fixedRecords = true)
                    if (content.pinned.isNotEmpty() && content.recent.isNotEmpty()) {
                        item(key = "pins-end", span = StaggeredGridItemSpan.FullLine) {
                            if (!content.pinsCollapsible) HorizontalDivider(Modifier.testTag("clipboard-pins-divider"), thickness = .5.dp,
                                color = colors.onSurface.copy(alpha = .18f))
                            else PinsFoldDivider(pinsActuallyExpanded, content.pinnedCount - content.pinned.size,
                                colors.onSurface, Modifier) { haptic(); changePinsExpansion(!pinsExpanded) }
                        }
                    }
                    if (selecting && content.recent.isNotEmpty()) sectionSelectAll(fixed = false)
                    if (strip == null) records(content.recent, fixedRecords = false)
                    else {
                        records(strip.before, fixedRecords = false)
                        if (strip.images.isNotEmpty()) item(key = CLIPBOARD_IMAGE_STRIP_KEY, span = StaggeredGridItemSpan.FullLine) {
                            androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().height(stripHeight)
                                .testTag("clipboard-image-strip"),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(strip.images.size, key = { strip.images[it].key }) { index ->
                                    RecordCard(strip.images[index], fixedRecords = false, previewHeight = stripHeight,
                                        modifier = Modifier.width(stripHeight))
                                }
                            }
                        }
                        records(strip.after, fixedRecords = false)
                    }
                    }
                    if (panelExpansion?.isInMotion != true) {
                        VerticalScrollEdgeHints(
                            canScrollBackward = gridState.canScrollBackward,
                            canScrollForward = gridState.canScrollForward,
                            fadeColor = clipboardPanelSurface(),
                            textColor = colors.onSurface,
                            pageKey = "${favoritesMode}:${tab.key}:${searchQuery.orEmpty()}",
                            layoutReady = gridState.layoutInfo.totalItemsCount > 0,
                            initialCanScrollForward = visibleCards.size > columns * 3,
                            staggeredGridState = gridState,
                            touchState = clipboardScrollHintTouch,
                        )
                    }
                }
            }
        }
        if (showRightRail) {
            // 右侧竖排 4 按钮区（对齐表情/符号键盘右侧列）：剪贴板、常用语、添加、设置。
            // 拖动预撑期间外层卡片向下偏移 clipboardDropPx，这里叠加等量反向偏移把 4 按钮钉在可见底边，
            // 保证拖动全程不拉伸、不掉出屏幕底边、松手不跳位。
            val topAddAction = if (favoritesMode) onAddFavorite else addPinned
            val railSlotHeight = (baseBoardHeightDp / 4f).dp
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .offset {
                        val dropPx = panelExpansion?.let {
                            it.visualDropDp * density
                        } ?: 0f
                        IntOffset(0, -dropPx.roundToInt())
                    }
                    .testTag("clipboard-actions-rail"),
                verticalArrangement = Arrangement.Bottom,
            ) {
                val railItemModifier: ColumnScope.() -> Modifier = {
                    Modifier.height(railSlotHeight).fillMaxWidth()
                }
                ClipboardRailButton(
                    icon = if (reorderingFavorites) Icons.Default.Close else com.kingzcheung.xime.keyboard.ToolbarButton.CLIPBOARD.icon,
                    label = if (reorderingFavorites) "取消" else "剪贴板",
                    selected = !reorderingFavorites && !favoritesMode,
                    enabled = true,
                    destructive = reorderingFavorites,
                    tag = if (reorderingFavorites) "clipboard-reorder-cancel" else "clipboard-rail-clipboard",
                    modifier = railItemModifier(),
                    onClick = {
                        haptic()
                        if (reorderingFavorites) {
                            exitFavoriteReorder()
                        } else if (favoritesMode) {
                            onToggleFavoritesMode?.invoke()
                        }
                    },
                )
                ClipboardRailButton(
                    icon = if (reorderingFavorites) Icons.Default.Check
                        else if (favoritesMode) Icons.Default.Star else Icons.Default.StarBorder,
                    label = if (reorderingFavorites) "完成" else "常用语",
                    selected = reorderingFavorites || favoritesMode,
                    enabled = reorderingFavorites || onToggleFavoritesMode != null,
                    tag = if (reorderingFavorites) "clipboard-reorder-confirm" else "clipboard-favorites",
                    modifier = railItemModifier(),
                    onClick = {
                        haptic()
                        if (reorderingFavorites) {
                            onReorderFavorites?.invoke(favoriteOrderDraft)
                            exitFavoriteReorder()
                        } else if (!favoritesMode) {
                            onToggleFavoritesMode?.invoke()
                        }
                    },
                )
                ClipboardRailButton(
                    icon = Icons.Default.Add,
                    label = "添加",
                    selected = false,
                    enabled = !reorderingFavorites && topAddAction != null,
                    tag = if (favoritesMode) "clipboard-top-add-favorite" else "clipboard-top-add",
                    modifier = railItemModifier(),
                    onClick = {
                        haptic()
                        topAddAction?.invoke()
                    },
                )
                ClipboardRailButton(
                    icon = Icons.Default.Settings,
                    label = "设置",
                    selected = menu,
                    enabled = !reorderingFavorites,
                    tag = "clipboard-more",
                    modifier = railItemModifier()
                        .onGloballyPositioned { moreBounds[0] = it.boundsInRoot() },
                    onClick = {
                        haptic()
                        moreAnchor = menuPosition(moreBounds[0], false)
                        menu = !menu
                    },
                    onLongClick = if (reorderingFavorites) null else onOpenSettings?.let { open ->
                        {
                            haptic()
                            menu = false
                            open()
                        }
                    },
                )
            }
        }
        }
        }
        }
        }
        // 常用语拖动排序时的悬浮跟手卡片（视觉样式对齐工具栏卡片 InlineQuickActionOverlay）。
        if (reorderingFavorites) {
            val draggedCard = draggingFavoriteCard
            val boardOrigin = boardCoordinates[0]?.takeIf { it.isAttached }?.boundsInRoot()?.topLeft
            if (draggedCard != null && boardOrigin != null && dragCardSize.width > 0f && dragCardSize.height > 0f) {
                val overlayDensity = LocalDensity.current
                val cardDensity = if (cardTextPercent == 100) overlayDensity
                    else androidx.compose.ui.unit.Density(overlayDensity.density, overlayDensity.fontScale * cardTextPercent / 100f)
                val previewCorner = clipboardCardCorner(draggingFavoriteFixed)
                val previewWidthDp = with(overlayDensity) { dragCardSize.width.toDp() }
                val previewHeightDp = with(overlayDensity) { dragCardSize.height.toDp() }
                val offsetInBoard = dragPointerRoot - boardOrigin - dragGrabOffset
                Box(
                    Modifier
                        .offset { IntOffset(offsetInBoard.x.roundToInt(), offsetInBoard.y.roundToInt()) }
                        .size(previewWidthDp, previewHeightDp)
                        .zIndex(21f)
                        .graphicsLayer {
                            scaleX = 1.03f
                            scaleY = 1.03f
                        }
                        .shadow(8.dp, RoundedCornerShape(previewCorner))
                        .testTag("clipboard-reorder-drag-preview")
                ) {
                    CompositionLocalProvider(LocalDensity provides cardDensity) {
                        ClipboardRecordCard(
                            card = draggedCard,
                            pinned = draggingFavoriteFixed,
                            chosen = false,
                            selecting = false,
                            keyboardFocused = true,
                            reordering = true,
                            previewHeight = if (draggingFavoriteFixed) ClipboardPinnedRowHeight else null,
                            maxLines = cardMaxLines,
                            imageHeight = imageHeight,
                            onClick = {},
                            onLongClick = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        itemMenu?.let { anchor ->
            val card = anchor.card
            val favorited = favoritesMode || isFavorited(card)
            val actions = buildList {
                if (!favoritesMode || onFavoritePinsChange != null || onToggleFavoritePinKey != null) {
                    add(LongPressMenuEntry(Icons.Default.PushPin, if (card.key in activePins) "取消固定" else "固定") {
                        haptic()
                        if (favoritesMode && onToggleFavoritePinKey != null) {
                            onToggleFavoritePinKey(card.key)
                        } else {
                            activeOnPinsChange(if (card.key in activePins) activePins - card.key else activePins + card.key)
                        }
                    })
                }
                val isSensitiveText = !favoritesMode && card is ClipboardCard.Text && card.item.sensitive
                if (favoritesMode) {
                    // 常用语模式长按不再展示「移出常用语」（只保留下方删除），替换为拖动排序入口。
                    if (onReorderFavorites != null && searchQuery == null && favoritesAll.size > 1) {
                        add(LongPressMenuEntry(Icons.Default.SwapVert, "排序", tag = "clipboard-item-reorder") {
                            haptic()
                            reorderingFavorites = true
                            favoriteOrderDraft = favoritesAll.map { it.key }
                            selecting = false
                            selected = emptySet()
                            menu = false
                            deleting = null
                            if (activePins.isNotEmpty()) pinsExpanded = true
                        })
                    }
                } else {
                    onToggleFavorite?.let { toggleFav ->
                        if (!isSensitiveText || favorited) {
                            add(LongPressMenuEntry(
                                if (favorited) Icons.Default.Star else Icons.Default.StarBorder,
                                if (favorited) "移出常用语" else "加入常用语",
                                tag = "clipboard-item-favorite",
                            ) { haptic(); toggleFav(card) })
                        }
                    }
                }
                if (isSensitiveText) {
                    // A kept password: no 拆字 (its pieces would be ordinary records), shown only on request.
                    val shown = card.key in revealed
                    add(LongPressMenuEntry(if (shown) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        if (shown) "隐藏" else "显示", tag = "clipboard-item-reveal") {
                        haptic()
                        revealed = if (shown) revealed - card.key else revealed + card.key
                    })
                    // Ordinary text hidden by mistake (user 11-09): back to an ordinary record, kept past the hour.
                    add(LongPressMenuEntry(Icons.Default.NoEncryption, "不是密码", tag = "clipboard-item-not-password") {
                        haptic()
                        revealed = revealed - card.key
                        ClipboardManager.getInstance(appContext).markNotSensitive(card.item.id, card.item.text)
                    })
                } else if (card is ClipboardCard.Text) {
                    add(LongPressMenuEntry(Icons.Default.ContentCut, "拆字") { haptic(); onSplit(card.item.text, card.item.id) })
                    if (favoritesMode) {
                        editFavoriteText?.let { edit -> add(LongPressMenuEntry(Icons.Default.Edit, "编辑") {
                            haptic()
                            edit(card.item.id, card.item.text, card.item.code, card.item.title)
                        }) }
                    } else {
                        editText?.let { edit -> add(LongPressMenuEntry(Icons.Default.Edit, "编辑") {
                            haptic()
                            edit(card.item.id, card.item.text, card.item.code)
                        }) }
                    }
                    onTranslateText?.let { translate -> add(LongPressMenuEntry(Icons.Default.Translate, "翻译",
                        tag = "clipboard-item-translate") { haptic(); translate(card.item.text) }) }
                }
                add(LongPressMenuEntry(Icons.Default.DoneAll, "多选") {
                    haptic(); selecting = true; selected = setOf(card.key)
                })
                add(LongPressMenuEntry(Icons.Default.DeleteOutline, "删除", colors.error) {
                    haptic()
                    clearingAll = false
                    clearingCategoryLabel = null
                    deleteMenuWidthPx = lastItemMenuWidthPx
                    deleteAnchor = anchor.position
                    deleting = listOf(card)
                })
            }
            keyboardMenuEntries[0] = actions
            LongPressMenuOverlay(anchor.position.bounds, anchor.position.occupied,
                onDismiss = { itemMenu = null }, menuItems = actions, highlightCorner = anchor.position.corner,
                focusedIndex = menuFocus.takeIf { keyboard?.active == true },
                onMeasuredWidth = { lastItemMenuWidthPx = it })
        }
        if (menu) {
            val actions = buildList {
                onOpenSettings?.let { action -> add(CompactActionMenuEntry(Icons.Default.Settings, "剪贴板设置",
                    tag = "clipboard-settings", onClick = { haptic(); action() })) }
                add(CompactActionMenuEntry(Icons.Default.DoneAll, "多选", enabled = cards.isNotEmpty(), tag = "clipboard-select") {
                    haptic(); selecting = true; selected = emptySet()
                })
                onListLayoutChange?.let { change ->
                    add(CompactActionMenuEntry(
                        if (listLayout) Icons.Default.GridView else Icons.Default.ViewAgenda,
                        if (listLayout) "切换为平铺" else "切换为列表",
                        tag = "clipboard-layout",
                    ) { haptic(); change(!listLayout) })
                }
                if (!favoritesMode) {
                    addPinned?.let { action -> add(CompactActionMenuEntry(Icons.Default.Edit,
                        "新增固定内容", tag = "clipboard-add-text", onClick = { haptic(); action() })) }
                }
                onAddFavorite?.let { action ->
                    add(CompactActionMenuEntry(Icons.Default.StarBorder,
                        "新增常用语", tag = "clipboard-add-favorite", onClick = { haptic(); action() }))
                }
                if (!favoritesMode) {
                    add(CompactActionMenuEntry(Icons.Default.Image, "添加图片", tag = "clipboard-pick", onClick = { haptic(); onPick() }))
                    onRecognizeDocument?.let { action -> add(CompactActionMenuEntry(Icons.Default.DocumentScanner,
                        "拍照识字", tag = "clipboard-ocr", onClick = { haptic(); action() })) }
                    add(CompactActionMenuEntry(Icons.Default.PhotoLibrary, if (photoAccess) "关闭最近截图" else "启用最近截图",
                        tag = "clipboard-photos", onClick = { haptic(); onPhotoAccess() }))
                    onPullRemote?.let { action -> add(CompactActionMenuEntry(Icons.Default.Sync, "同步", tag = "clipboard-sync", onClick = { haptic(); action() })) }
                }
                closeAfterPaste?.let { on -> add(CompactActionMenuEntry(
                    if (on) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank, "上屏后自动关闭剪贴板",
                    tag = "clipboard-close-after-paste") { haptic(); onCloseAfterPasteChange(!on) }) }
                if (!favoritesMode) {
                    val activeFilter = (tab as? ClipboardTab.Category)?.filter ?: ClipboardFilter.ALL
                    val isCategoryScoped = activeFilter != ClipboardFilter.ALL
                    val clearTargets = if (isCategoryScoped) cards.filterNot { it.key in pins } else all.filterNot { it.key in pins }
                    val clearLabel = if (isCategoryScoped) "清空「${activeFilter.label}」未固定" else "清空未固定"
                    add(CompactActionMenuEntry(Icons.Default.DeleteOutline, clearLabel, colors.error,
                        enabled = clearTargets.isNotEmpty(), tag = "clipboard-clear") {
                        haptic()
                        deleteAnchor = moreAnchor
                        clearingAll = !isCategoryScoped && onClearUnpinned != null
                        clearingCategoryLabel = if (isCategoryScoped) activeFilter.label else null
                        deleteMenuWidthPx = null
                        deleting = clearTargets
                    })
                }
            }
            CompactActionMenu(moreAnchor.bounds, actions, onDismiss = { menu = false },
                occupiedBounds = emptyList(), preferSide = true, tag = "clipboard-more-menu",
                surfaceTag = "clipboard-board-action-card", animate = false, shadowElevation = 0.dp)
        }
        deleting?.let { records ->
            val imageCount = records.count { it is ClipboardCard.Image }
            // Clearing all counts the whole unfixed history, including pages not read yet.
            val textCount = if (clearingAll && unpinnedTextTotal >= 0) unpinnedTextTotal else records.size - imageCount
            val catPrefix = clearingCategoryLabel?.let { "「$it」中 " }.orEmpty()
            val title = when {
                imageCount == 0 -> "删除 ${catPrefix}$textCount 条文本记录？"
                textCount == 0 -> "删除 ${catPrefix}$imageCount 条图片记录？"
                else -> "删除 ${catPrefix}$textCount 条文本和 $imageCount 条图片记录？"
            }
            val actions = listOf(
                CompactActionMenuEntry(Icons.Default.DeleteOutline, "删除", colors.error, tag = "clipboard-confirm-delete") {
                    haptic()
                    val clearAll = clearingAll && onClearUnpinned != null
                    clearingAll = false
                    clearingCategoryLabel = null
                    deleteMenuWidthPx = null
                    val keys = records.mapTo(mutableSetOf()) { it.key }
                    removing = removing + keys
                    if (favoritesMode) {
                        onRemoveFavorites?.invoke(records)
                    } else {
                        if (clearAll) onClearUnpinned.invoke(records) else onRemove(records)
                        onPinsChange(pins - keys)
                    }
                    selected = emptySet(); selecting = false
                },
                CompactActionMenuEntry(Icons.Default.Close, "取消", tag = "clipboard-cancel-delete") { haptic() },
            )
            // Same anchored card as the record actions, in the same place, at full touch size.
            if (itemMenu == null) keyboardMenuEntries[0] = actions
            LongPressMenuOverlay(deleteAnchor.bounds, deleteAnchor.occupied,
                onDismiss = { deleting = null; clearingAll = false; clearingCategoryLabel = null; deleteMenuWidthPx = null },
                menuItems = actions, title = title, focusedIndex = menuFocus.takeIf { keyboard?.active == true },
                highlightCorner = deleteAnchor.corner,
                preferredWidthPx = deleteMenuWidthPx,
                message = if (imageCount > 0) "只移除剪贴板记录，保留原始图片。" else null,
                tag = "clipboard-delete-menu", surfaceTag = "clipboard-board-action-card")
        }
    }
}

@Composable
private fun CompactClipboardFilter(label: String, isSelected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalKeyboardInputPreferences.current.frostedGlass
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(isSelected) { if (isSelected) bringIntoView.bringIntoView() }
    Box(modifier.bringIntoViewRequester(bringIntoView).heightIn(min = PanelCategoryHeight).clip(RoundedCornerShape(6.dp))
        .background(if (isSelected) frostedKeyColor(colors.secondaryContainer, colors.onSurface, glass) else Color.Transparent)
        .semantics { selected = isSelected }
        .clickable(role = Role.Tab, onClick = onClick)
        .padding(horizontal = 6.dp, vertical = PanelCategoryVerticalPadding), contentAlignment = Alignment.Center) {
        Text(label, color = if (isSelected) colors.onSecondaryContainer else colors.onSurfaceVariant,
            fontSize = 13.sp, lineHeight = 18.sp, fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1)
    }
}

@Composable
private fun CompactClipboardSearchChip(query: String, onClear: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalKeyboardInputPreferences.current.frostedGlass
    val fg = colors.onSecondaryContainer
    Row(
        modifier
            .heightIn(min = PanelCategoryHeight)
            .clip(RoundedCornerShape(6.dp))
            .background(frostedKeyColor(colors.secondaryContainer, colors.onSurface, glass))
            .semantics { selected = true }
            .clickable(role = Role.Button, onClickLabel = "清除搜索", onClick = onClear)
            .padding(horizontal = 6.dp, vertical = PanelCategoryVerticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(15.dp), tint = fg)
        Text(
            text = query,
            color = fg,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
        Icon(Icons.Default.Close, contentDescription = "清除搜索", modifier = Modifier.size(14.dp), tint = fg.copy(alpha = 0.8f))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClipboardRecordCard(
    card: ClipboardCard, pinned: Boolean, chosen: Boolean, selecting: Boolean,
    keyboardFocused: Boolean, previewHeight: Dp?, maxLines: Int = 4,
    /** A recent picture without [previewHeight]: how tall, from its width, the records area and the picture. */
    imageHeight: ClipboardImageHeight = ClipboardImageHeight.STANDARD, recordsHeightDp: Float = Float.MAX_VALUE,
    /** A kept password not asked to be shown: dots instead of its text (#95). */
    masked: Boolean = false,
    reordering: Boolean = false,
    onImageLoadFailed: ((String) -> Unit)? = null,
    onClick: () -> Unit, onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalKeyboardInputPreferences.current.frostedGlass
    val highlighted = chosen || keyboardFocused
    val shape = RoundedCornerShape(clipboardCardCorner(previewHeight == ClipboardPinnedRowHeight))
    val oneLine = previewHeight == ClipboardPinnedRowHeight
    val panelSurface = clipboardPanelSurface()
    val liquid = com.kingzcheung.xime.ui.theme.LiquidGlass.surfacesOn()
    BoxWithConstraints(modifier.fillMaxWidth()
        .then(if (previewHeight != null) Modifier.height(previewHeight) else Modifier)
        .clip(shape)
        // 与拆字内容框保持同一背景色（MaterialTheme.colorScheme.surface）。
        .background(if (highlighted) colors.secondaryContainer else colors.surface)
        // 黑白主题深色是纯黑底：卡片不铺灰，靠描边看出边界（与设置页卡片的 idleBorderAlpha 一致，#82）。
        // 液态玻璃：没选中的卡片用按键同款细亮边代替淡描边；选中、键盘焦点的 2dp 强调色描边不变。
        .then(
            when {
                highlighted -> Modifier.border(2.dp, colors.primary, shape)
                reordering -> Modifier.border(1.dp, colors.primary.copy(alpha = 0.35f), shape)
                liquid -> Modifier.liquidGlassEdge(clipboardCardCorner(oneLine))
                else -> Modifier.border(.5.dp,
                    colors.onSurface.copy(alpha = if (panelSurface.isNearBlack()) idleBorderAlpha(panelSurface) else .08f), shape)
            }
        )
        .semantics {
            focused = keyboardFocused
            if (selecting) selected = chosen
            if (!masked && card is ClipboardCard.Text && card.item.title.isNotBlank()) {
                contentDescription = "${card.item.title}，常用语"
            }
        }
        .testTag("clipboard-card:${card.key}")
        .combinedClickable(
            enabled = !reordering,
            role = if (selecting) Role.Checkbox else Role.Button,
            hapticFeedbackEnabled = false,
            onClick = onClick,
            onLongClick = onLongClick,
            onLongClickLabel = if (selecting) "切换选择" else "更多操作",
        )) {
        when (card) {
            is ClipboardCard.Text -> {
                val showTitle = !masked && card.item.title.isNotBlank()
                val textColor = if (highlighted) colors.onSecondaryContainer else colors.onSurface
                val containerModifier = Modifier.align(Alignment.CenterStart).fillMaxWidth()
                    .heightIn(min = if (previewHeight == null) ClipboardPinnedRowHeight else 0.dp)
                    .wrapContentHeight(Alignment.CenterVertically)
                    .padding(start = if (selecting) 28.dp else 8.dp,
                        end = if (pinned) 26.dp else 8.dp, top = if (oneLine) 0.dp else 8.dp, bottom = if (oneLine) 0.dp else 8.dp)
                if (showTitle) {
                    Row(modifier = containerModifier, verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Label,
                            contentDescription = null,
                            tint = (if (highlighted) textColor else colors.primary).copy(alpha = 0.85f),
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = card.item.title,
                            color = if (highlighted) textColor else colors.primary,
                            fontSize = 16.sp,
                            lineHeight = 23.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = if (oneLine) 1 else if (previewHeight != null) 3 else maxLines,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Text(
                        if (masked) com.kingzcheung.xime.clipboard.ClipboardLinkChoices.SENSITIVE_MASK
                        else clipboardPreviewText(card.item.text),
                        // A one-line record is as tall as a pinned row and its line sits in the middle; the old
                        // 48dp floor left a strip under the text (user 10-30). Longer text grows the card.
                        modifier = containerModifier,
                        color = textColor,
                        fontSize = 16.sp,
                        lineHeight = 23.sp,
                        maxLines = if (oneLine) 1 else if (previewHeight != null) 3 else maxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            is ClipboardCard.Image -> {
                val context = LocalContext.current
                val density = LocalDensity.current
                val widthPx = constraints.maxWidth.coerceAtLeast(1)
                val uri = card.item.uri
                // Only 「完整」「按图片比例」 read the picture's size; a known one is used at once, so reopening never jumps.
                val aspect by produceState(ClipboardImageAspect.cached(uri), uri, imageHeight) {
                    if (imageHeight.followsPicture && value == null)
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            ClipboardImageAspect.read(context, uri)
                        }
                }
                val cardHeight = previewHeight ?: clipboardImageCardHeight(imageHeight,
                    with(density) { widthPx.toDp().value }, recordsHeightDp, aspect).dp
                val heightPx = with(density) { cardHeight.roundToPx() }
                val thumbnail = remember(context, card.item.uri, widthPx, heightPx) {
                    ImageRequest.Builder(context).data(card.item.uri)
                        .size(widthPx, heightPx.coerceAtLeast(1)).build()
                }
                // 「完整」fills the card's width like the others (user 11-18: a tall screenshot shown whole left wide
                // empty strips on both sides). The card already follows the picture's shape, so only a picture taller
                // than the board is cut, and it keeps its top (a screenshot's top is what tells it apart).
                val keepTop = previewHeight == null && imageHeight == ClipboardImageHeight.FULL
                AsyncImage(thumbnail, card.item.label, contentScale = ContentScale.Crop,
                    alignment = if (keepTop) Alignment.TopCenter else Alignment.Center,
                    onError = { onImageLoadFailed?.invoke(uri) },
                    modifier = if (previewHeight == null) Modifier.fillMaxWidth().height(cardHeight)
                    else Modifier.fillMaxSize())
            }
        }
        if (pinned) Icon(
            imageVector = Icons.Default.PushPin,
            contentDescription = "已固定",
            tint = colors.onSurfaceVariant.copy(alpha = 0.78f),
            modifier = Modifier
                .align(if (oneLine) Alignment.CenterEnd else Alignment.TopEnd)
                .padding(6.dp)
                .size(15.dp)
                .testTag("clipboard-pin:${card.key}"),
        )
        if (selecting) {
            ClipboardCardBadge(if (chosen) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                if (chosen) "已选" else "未选", Modifier.align(Alignment.TopStart).padding(4.dp)
                    .semantics { selected = chosen; role = Role.Checkbox }, "clipboard-selection:${card.key}")
        }
    }
}

@Composable
private fun CompactClipboardAction(icon: ImageVector, description: String, onClick: () -> Unit, tag: String,
    enabled: Boolean = true, active: Boolean = false, label: String? = null, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalKeyboardInputPreferences.current.frostedGlass
    val color = (if (active) colors.onSecondaryContainer else colors.onSurfaceVariant)
        .copy(alpha = if (enabled) 1f else .38f)
    Row(modifier.heightIn(min = PanelCategoryHeight).widthIn(min = 28.dp).clip(RoundedCornerShape(6.dp))
        .background(if (active) frostedKeyColor(colors.secondaryContainer, colors.onSurface, glass) else Color.Transparent)
        .testTag(tag).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 4.dp), horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, description, Modifier.size(16.dp), tint = color)
        if (label != null) Text(label, color = color, fontSize = 12.sp, lineHeight = 18.sp,
            maxLines = 1, modifier = Modifier.padding(start = 2.dp))
    }
}

/** 多选时一栏的全选：圈 + 「全选固定 3」，整行可点。 */
@Composable
private fun ClipboardSectionSelectAll(label: String, all: Boolean, tag: String, modifier: Modifier, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier.fillMaxWidth().heightIn(min = 32.dp).clip(RoundedCornerShape(6.dp))
        .semantics { selected = all }
        .clickable(role = Role.Checkbox, onClickLabel = if (all) "取消这一栏的全选" else "全选这一栏", onClick = onClick)
        .testTag(tag).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (all) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null, Modifier.size(18.dp), tint = color)
        Text(label, color = color, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun ClipboardCardBadge(icon: ImageVector, description: String, modifier: Modifier, tag: String) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.testTag(tag).clip(RoundedCornerShape(4.dp))
        .background(frostedKeyColor(clipboardCardColor(), colors.onSurface,
            LocalKeyboardInputPreferences.current.frostedGlass)).padding(2.dp)) {
        Icon(icon, description, Modifier.size(16.dp), tint = colors.onSurface)
    }
}

/**
 * 固定内容折叠时，分隔线中间放一个带箭头的标签（“展开 N 条”/“收起”），整条线都可点：
 * 一眼能看出下面还有内容、这里可以展开；展开后箭头朝上，点一下收起。
 */
@androidx.compose.runtime.Composable
private fun PinsFoldDivider(expanded: Boolean, hidden: Int, content: androidx.compose.ui.graphics.Color,
    modifier: Modifier, onToggle: () -> Unit) {
    val line = content.copy(alpha = .22f)
    androidx.compose.foundation.layout.Row(
        modifier.fillMaxWidth().heightIn(min = 24.dp).testTag("clipboard-pins-divider")
            .semantics { stateDescription = if (expanded) "已展开" else "已收起" }
            .clickable(role = androidx.compose.ui.semantics.Role.Button,
                onClickLabel = if (expanded) "收起" else "展开 $hidden 条", onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HorizontalDivider(Modifier.weight(1f), thickness = .5.dp, color = line)
        PinsFoldPill(if (expanded) "收起" else "展开 $hidden 条", expanded, content,
            Modifier.padding(horizontal = 8.dp).testTag("clipboard-pins-fold"))
        HorizontalDivider(Modifier.weight(1f), thickness = .5.dp, color = line)
    }
}

/** 固定内容的展开/收起胶囊：分隔线中间和工具栏右上角共用同一个样子。 */
@Composable
private fun PinsFoldPill(label: String, expanded: Boolean, content: Color, modifier: Modifier = Modifier) {
    val line = content.copy(alpha = .22f)
    val tint = content.copy(alpha = .78f)
    Row(modifier.clip(RoundedCornerShape(50)).border(.5.dp, line, RoundedCornerShape(50))
        .padding(start = 10.dp, end = 6.dp, top = 1.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = tint, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null,
            Modifier.size(18.dp), tint = tint)
    }
}

/** One fixed height for a pinned record: a single line of text, or a thin strip of a picture. */
internal val ClipboardPinnedRowHeight = 40.dp

/**
 * 解析剪贴板面板的实际底色。
 * iOS 渐变等梯度/图片皮肤在 MaterialTheme 里沿用了纯黑 fallback surface，
 * 若不回退到调色板的 visible surface，文字框会呈纯黑方块（黑白纯黑主题两者皆近黑，仍保持纯黑）。
 */
@Composable
private fun clipboardPanelSurface(): Color {
    val colors = MaterialTheme.colorScheme
    val palette = com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current
    return if (colors.surface.isNearBlack() && palette != null && !palette.surface.isNearBlack()) {
        palette.surface
    } else {
        colors.surface
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClipboardRailButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val palette = com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current
    val glass = LocalKeyboardInputPreferences.current.frostedGlass
    val accent = palette?.accent ?: colors.primary
    val corner = LocalKeyCornerRadius.current
    val shape = RoundedCornerShape(corner)
    val liquid = com.kingzcheung.xime.ui.theme.LiquidGlass.surfacesOn()
    val baseColor = when {
        destructive -> if (glass.enabled) colors.error.copy(alpha = 0.82f) else colors.error
        selected -> androidx.compose.ui.graphics.lerp(clipboardCardColor(), accent, 0.22f)
        else -> clipboardCardColor()
    }
    val fgColor = when {
        destructive -> colors.onError.copy(alpha = if (enabled) 1f else .38f)
        selected -> accent.copy(alpha = if (enabled) 1f else .38f)
        else -> colors.onSurface.copy(alpha = if (enabled) 1f else .38f)
    }
    Column(
        modifier = modifier
            .padding(scaledKeyVisualPadding())
            .clip(shape)
            .background(if (destructive) baseColor else frostedKeyColor(baseColor, colors.onSurface, glass))
            .then(
                when {
                    destructive -> Modifier.border(1.dp, colors.error, shape)
                    selected -> Modifier.border(1.dp, accent.copy(alpha = 0.55f), shape)
                    liquid -> Modifier.liquidGlassEdge(corner)
                    else -> Modifier.border(.5.dp, colors.onSurface.copy(alpha = .10f), shape)
                }
            )
            .semantics { this.selected = selected }
            .testTag(tag)
            .combinedClickable(
                enabled = enabled,
                role = Role.Button,
                hapticFeedbackEnabled = false,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, label, Modifier.size(17.dp), tint = fgColor)
        Spacer(Modifier.height(1.dp))
        Text(
            label,
            color = fgColor,
            fontSize = 10.5.sp,
            lineHeight = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 剪贴板卡片底色：优先使用当前主题键帽色（若与面板底面有清晰明暗区分），否则适度提亮避免发暗发灰。
 */
@Composable
private fun clipboardCardColor(): Color {
    val colors = MaterialTheme.colorScheme
    val palette = com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current
    val surface = clipboardPanelSurface()
    val dark = surface.luminance() < .5f
    val keyColor = palette?.key?.copy(alpha = 1f)
    if (keyColor != null) {
        val surfaceLum = surface.luminance()
        val keyLum = keyColor.luminance()
        if (dark && keyLum >= surfaceLum + 0.04f) return keyColor
        if (!dark && keyLum > surfaceLum + 0.02f) return keyColor
    }
    return if (dark) {
        androidx.compose.ui.graphics.lerp(surface, colors.onSurface, .20f).copy(alpha = 1f)
    } else if (surface.luminance() > 0.94f) {
        androidx.compose.ui.graphics.lerp(surface, colors.onSurface, .04f).copy(alpha = 1f)
    } else {
        androidx.compose.ui.graphics.lerp(surface, colors.surfaceContainerLowest, .65f).copy(alpha = 1f)
    }
}
