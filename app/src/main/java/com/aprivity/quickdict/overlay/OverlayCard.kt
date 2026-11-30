package com.aprivity.quickdict.overlay

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.aprivity.quickdict.data.CsvExporter
import com.aprivity.quickdict.data.DictionaryRepository
import com.aprivity.quickdict.data.SearchResult
import com.aprivity.quickdict.data.Spelling
import com.aprivity.quickdict.data.Suggestion
import com.aprivity.quickdict.data.VocabularyStore
import com.aprivity.quickdict.data.WordEntry
import com.aprivity.quickdict.speech.OfflineSpeaker
import java.util.concurrent.ExecutorService

internal class OverlayCard(
    context: Context,
    private val dictionary: DictionaryRepository,
    private val vocabulary: VocabularyStore,
    private val speaker: OfflineSpeaker,
    private val worker: ExecutorService,
    private val collapse: () -> Unit
) : LinearLayout(context) {
    private val main = Handler(Looper.getMainLooper())
    private val shortcutRouter = CardShortcutRouter()
    private val title = label("QuickDict", 13f, secondaryText)
    private val searchPanel = LinearLayout(context).apply { orientation = VERTICAL }
    private val favoritesPanel = LinearLayout(context).apply { orientation = VERTICAL; visibility = GONE }
    private val input = EditText(context).apply {
        textSize = 17f; setSingleLine(true)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        filters = arrayOf(InputFilter.LengthFilter(64))
        setTextColor(mainText); setHintTextColor(secondaryText)
        hint = "输入英文单词"
        background = context.rounded(0xFF2B333C.toInt(), 8)
        setPadding(context.dp(10), 0, context.dp(10), 0)
        setSelectAllOnFocus(false)
        isFocusableInTouchMode = true
    }
    private val candidateList = LinearLayout(context).apply { orientation = VERTICAL; visibility = GONE }
    private val resultPanel = LinearLayout(context).apply { orientation = VERTICAL; visibility = GONE }
    private val word = label("", 20f, mainText).apply {
        typeface = Typeface.DEFAULT_BOLD; maxLines = 2; ellipsize = TextUtils.TruncateAt.END
    }
    private val phonetic = label("", 14f, secondaryText).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    private val meaning = label("", 15f, mainText).apply {
        maxLines = 3; ellipsize = TextUtils.TruncateAt.END
        setPadding(0, context.dp(5), 0, 0)
    }
    private val star = context.action("☆", "加入生词本（Ctrl+S）") { toggleFavorite() }
    private val sound = context.action("▶", "离线发音") {
        current?.let {
            if (!speaker.speak(it.word)) toast("请在系统文字转语音设置安装离线英语语音")
        }
    }
    private val shortcutHint = label("↑↓ 选词 · Enter 查词 · Ctrl+S 收藏/取消\nEsc / Alt+Space 收起", 11f, secondaryText)
    private val status = label("", 12f, secondaryText).apply { visibility = GONE }
    private val favoritesCount = label("", 12f, secondaryText)
    private val adapter = FavoriteAdapter()
    private val favoritesList = ListView(context).apply {
        adapter = this@OverlayCard.adapter
        divider = null; isFocusable = false; isFocusableInTouchMode = false
        cacheColorHint = Color.TRANSPARENT
    }
    private var showingFavorites = false
    private var visible = false
    private var destroyed = false
    private var updatingInput = false
    private var focusPending = false
    private var current: WordEntry? = null
    private var suggestions = emptyList<Suggestion>()
    private var selected = -1
    private var generation = 0L
    private var pendingSearch: Runnable? = null

    init {
        orientation = VERTICAL
        background = context.rounded(0xED171D24.toInt(), 14)
        setPadding(context.dp(10), context.dp(8), context.dp(10), context.dp(10))
        val header = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LayoutParams(0, -2, 1f))
            addView(context.action("☰", "切换查词 / 生词本") { switchPanel(!showingFavorites) })
            addView(context.action("−", "收起悬浮窗（Esc / Alt+Space）") { collapse() })
        }
        addView(header, LayoutParams(-1, -2))
        addView(searchPanel, LayoutParams(-1, -2))
        addView(favoritesPanel, LayoutParams(-1, -2))
        addView(shortcutHint, LayoutParams(-1, -2).apply { topMargin = context.dp(8) })
        searchPanel.addView(input, LayoutParams(-1, context.dp(42)).apply { topMargin = context.dp(6) })
        searchPanel.addView(candidateList, LayoutParams(-1, -2))
        searchPanel.addView(status, LayoutParams(-1, -2).apply { topMargin = context.dp(6) })
        searchPanel.addView(resultPanel, LayoutParams(-1, -2).apply { topMargin = context.dp(8) })
        val resultHeader = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(word, LayoutParams(0, -2, 1f))
            addView(sound)
            addView(star)
        }
        resultPanel.addView(resultHeader)
        resultPanel.addView(phonetic, LayoutParams(-1, -2))
        resultPanel.addView(meaning, LayoutParams(-1, -2))
        val favoriteHeader = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(favoritesCount, LayoutParams(0, -2, 1f))
            addView(context.action("CSV ↓", "导出生词本 CSV") { exportFavorites() })
        }
        favoritesPanel.addView(favoriteHeader)
        favoritesPanel.addView(favoritesList, LayoutParams(-1, context.dp(218)))
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!updatingInput) {
                    clearResult()
                    scheduleSearch(false)
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        input.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_DONE) {
                submit()
                true
            } else false
        }
    }

    fun reveal() {
        visible = true
        switchPanel(false, false)
        focusPending = !hasWindowFocus()
        focusInput()
        if (current == null && input.text.isNotBlank()) scheduleSearch(false)
        else current?.let { refreshStar(it) }
    }

    fun hide() {
        visible = false
        shortcutRouter.reset()
        focusPending = false
        invalidateSearch()
        hideKeyboard()
        input.clearFocus()
    }

    fun dispose() {
        destroyed = true
        hide()
        main.removeCallbacksAndMessages(null)
    }

    fun windowFocused() {
        if (visible && focusPending && !showingFavorites) {
            focusPending = false
            focusInput()
        }
    }

    private fun hasPhysicalKeyboard(): Boolean {
        val config = resources.configuration
        return config.keyboard == Configuration.KEYBOARD_QWERTY &&
            config.hardKeyboardHidden != Configuration.HARDKEYBOARDHIDDEN_YES
    }

    private fun focusInput(select: Boolean = true) {
        input.showSoftInputOnFocus = !hasPhysicalKeyboard()
        input.requestFocus()
        if (select) input.selectAll()
        if (!hasPhysicalKeyboard() && hasWindowFocus()) {
            val manager = context.getSystemService(InputMethodManager::class.java)
            input.post {
                if (visible && !showingFavorites && input.hasFocus() && !hasPhysicalKeyboard()) {
                    manager.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
                }
            }
        }
    }

    private fun hideKeyboard() {
        input.windowToken?.let { token ->
            context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(token, 0)
        }
    }

    fun handleShortcutKey(event: KeyEvent): Boolean {
        val decision = shortcutRouter.route(
            expanded = visible, keyCode = event.keyCode, action = event.action,
            deviceId = event.deviceId, downTime = event.downTime, repeatCount = event.repeatCount,
            canceled = event.isCanceled, ctrl = event.isCtrlPressed, alt = event.isAltPressed,
            shift = event.isShiftPressed, meta = event.isMetaPressed, searchPanel = !showingFavorites
        )
        when (decision.command) {
            CardShortcutRouter.Command.CLOSE -> collapse()
            CardShortcutRouter.Command.TOGGLE_FAVORITE -> toggleFavoriteFromKeyboard()
            null -> Unit
        }
        return decision.consumed
    }

    fun handleKey(event: KeyEvent): Boolean {
        if (!visible || showingFavorites) return false
        val code = event.keyCode
        val handled = code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN ||
            code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
        if (!handled) return false
        if (event.action == KeyEvent.ACTION_DOWN) {
            when {
                code == KeyEvent.KEYCODE_DPAD_UP -> moveCandidate(-1)
                code == KeyEvent.KEYCODE_DPAD_DOWN -> moveCandidate(1)
                (code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER) &&
                    event.repeatCount == 0 -> submit()
            }
        }
        return true
    }

    private fun invalidateSearch() {
        generation++
        pendingSearch?.let { main.removeCallbacks(it) }
        pendingSearch = null
    }

    private fun scheduleSearch(submitted: Boolean) {
        invalidateSearch()
        val query = Spelling.normalize(input.text.toString())
        clearCandidates()
        status.visibility = GONE
        if (query.isEmpty()) return
        if (!Spelling.isValid(query)) {
            showStatus("请输入英文单词")
            return
        }
        val token = generation
        val task = Runnable {
            worker.execute {
                val found = runCatching { dictionary.lookup(query) }
                val favorited = if (submitted) found.getOrNull()?.exact?.let {
                    runCatching { vocabulary.contains(it.key) }.getOrDefault(false)
                } ?: false else false
                main.post {
                    if (destroyed || !visible || showingFavorites || generation != token) return@post
                    found.onSuccess { result -> applyResult(result, submitted, favorited) }
                        .onFailure { showStatus("词库读取失败，请检查安装包"); clearCandidates() }
                }
            }
        }
        if (submitted) task.run() else {
            pendingSearch = task
            main.postDelayed(task, 100)
        }
    }

    private fun applyResult(result: SearchResult, submitted: Boolean, favorited: Boolean) {
        if (submitted && result.exact != null) {
            clearCandidates()
            showEntry(result.exact, favorited)
        } else {
            suggestions = result.suggestions
            selected = -1
            renderCandidates()
            if (suggestions.isEmpty()) showStatus("未找到该单词")
            else if (submitted) showStatus("请选择候选词")
        }
    }

    private fun showStatus(message: String) { status.text = message; status.visibility = VISIBLE }

    private fun renderCandidates() {
        candidateList.removeAllViews()
        candidateList.visibility = if (suggestions.isEmpty()) GONE else VISIBLE
        suggestions.forEachIndexed { index, candidate ->
            val row = label(
                (if (candidate.correction) "≈  " else "") + candidate.entry.word, 15f,
                if (index == selected) accentText else mainText
            ).apply {
                gravity = Gravity.CENTER_VERTICAL
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                setPadding(context.dp(10), 0, context.dp(8), 0)
                background = context.rounded(if (index == selected) 0xFF344659.toInt() else Color.TRANSPARENT, 6)
                isClickable = true
                isFocusable = false
                setOnClickListener { choose(candidate.entry) }
            }
            candidateList.addView(row, LayoutParams(-1, context.dp(30)))
        }
    }

    private fun clearCandidates() {
        suggestions = emptyList()
        selected = -1
        renderCandidates()
    }

    private fun moveCandidate(direction: Int) {
        if (suggestions.isEmpty()) return
        selected = if (selected < 0) {
            if (direction > 0) 0 else suggestions.lastIndex
        } else ((selected + direction + suggestions.size) % suggestions.size)
        renderCandidates()
    }

    private fun submit() {
        suggestions.getOrNull(selected)?.entry?.let { choose(it); return }
        scheduleSearch(true)
    }

    private fun choose(entry: WordEntry) {
        invalidateSearch()
        updatingInput = true
        input.setText(entry.word)
        input.setSelection(input.length())
        updatingInput = false
        clearCandidates()
        showEntry(entry, false)
        refreshStar(entry)
        input.requestFocus()
    }

    private fun refreshStar(entry: WordEntry) {
        val token = generation
        worker.execute {
            val saved = runCatching { vocabulary.contains(entry.key) }
            main.post {
                if (!destroyed && token == generation && current?.key == entry.key)
                    saved.onSuccess { updateStar(it) }
            }
        }
    }

    private fun showEntry(entry: WordEntry, favorited: Boolean) {
        current = entry
        status.visibility = GONE
        word.text = entry.word
        phonetic.text = entry.phonetic.takeIf { it.isNotBlank() }?.let { "/$it/" } ?: "—"
        meaning.text = entry.translation
        updateStar(favorited)
        resultPanel.visibility = VISIBLE
    }

    private fun clearResult() {
        current = null
        resultPanel.visibility = GONE
    }

    private fun updateStar(saved: Boolean) {
        star.text = if (saved) "★" else "☆"
        star.setTextColor(if (saved) 0xFFFFD36A.toInt() else mainText)
        star.contentDescription = if (saved) "移出生词本（Ctrl+S）" else "加入生词本（Ctrl+S）"
    }

    private fun toggleFavorite() {
        current?.let { toggleFavorite(it) }
    }

    // Keyboard users may save the exact typed word or the highlighted candidate
    // directly, without needing to press Enter first.
    private fun toggleFavoriteFromKeyboard() {
        current?.let { toggleFavorite(it); return }
        suggestions.getOrNull(selected)?.entry?.let {
            choose(it)
            toggleFavorite(it)
            return
        }
        val query = Spelling.normalize(input.text.toString())
        if (!Spelling.isValid(query)) {
            toast("请先输入英文单词")
            return
        }
        invalidateSearch()
        val token = generation
        worker.execute {
            val lookup = runCatching { dictionary.lookup(query) }
            val entry = lookup.getOrNull()?.exact
            val saved = entry?.let { runCatching { vocabulary.toggle(it) } }
            main.post {
                if (destroyed) return@post
                if (entry != null) {
                    saved?.onSuccess { isSaved -> toast(favoriteMessage(entry, isSaved)) }
                        ?.onFailure { toast("收藏操作失败") }
                }
                if (!visible || showingFavorites || generation != token) return@post
                lookup.onSuccess { result ->
                    if (entry != null && saved?.isSuccess == true) {
                        clearCandidates()
                        showEntry(entry, saved.getOrThrow())
                    } else if (entry != null) {
                        clearCandidates()
                        showEntry(entry, false)
                        refreshStar(entry)
                    } else {
                        applyResult(result, true, false)
                        toast("未找到精确词条，请选择候选词后再收藏")
                    }
                }.onFailure { showStatus("词库读取失败"); toast("收藏操作失败") }
            }
        }
    }

    private fun favoriteMessage(entry: WordEntry, saved: Boolean) =
        if (saved) "已收藏：${entry.word}" else "已取消收藏：${entry.word}"

    private fun toggleFavorite(entry: WordEntry) {
        worker.execute {
            val saved = runCatching { vocabulary.toggle(entry) }
            main.post {
                if (destroyed) return@post
                saved.onSuccess {
                    if (current?.key == entry.key) updateStar(it)
                    toast(favoriteMessage(entry, it))
                    if (showingFavorites && visible) refreshFavorites()
                }.onFailure { toast("收藏操作失败") }
            }
        }
    }

    private fun switchPanel(show: Boolean, refocus: Boolean = true) {
        showingFavorites = show
        title.text = if (show) "生词本" else "QuickDict"
        shortcutHint.text = if (show) "Esc / Alt+Space 收起" else
            "↑↓ 选词 · Enter 查词 · Ctrl+S 收藏/取消\nEsc / Alt+Space 收起"
        searchPanel.visibility = if (show) GONE else VISIBLE
        favoritesPanel.visibility = if (show) VISIBLE else GONE
        if (show) {
            invalidateSearch()
            hideKeyboard()
            input.clearFocus()
            refreshFavorites()
        } else if (refocus) {
            focusInput()
            if (current == null && input.text.isNotBlank()) scheduleSearch(false)
        }
    }

    private fun refreshFavorites() {
        worker.execute {
            val result = runCatching { vocabulary.all() }
            main.post {
                if (destroyed || !visible || !showingFavorites) return@post
                result.onSuccess {
                    adapter.words = it
                    adapter.notifyDataSetChanged()
                    favoritesCount.text = if (it.isEmpty()) "暂无收藏" else "${it.size} 个单词"
                }.onFailure { toast("生词本读取失败") }
            }
        }
    }

    private fun removeFavorite(entry: WordEntry) {
        worker.execute {
            val result = runCatching { vocabulary.remove(entry.key) }
            main.post {
                if (destroyed) return@post
                result.onSuccess {
                    if (current?.key == entry.key) updateStar(false)
                    refreshFavorites()
                }.onFailure { toast("删除失败") }
            }
        }
    }

    private fun exportFavorites() {
        worker.execute {
            val result = runCatching { CsvExporter.export(context, vocabulary.all()) }
            main.post {
                if (destroyed) return@post
                result.onSuccess { toast("已导出：$it", true) }
                    .onFailure { toast("导出失败：${it.message ?: "无法写入 Documents"}", true) }
            }
        }
    }

    private inner class FavoriteAdapter : BaseAdapter() {
        var words = emptyList<WordEntry>()
        override fun getCount() = words.size
        override fun getItem(position: Int) = words[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val entry = getItem(position)
            return (convertView as? FavoriteRow ?: FavoriteRow()).apply { bind(entry) }
        }
    }

    private inner class FavoriteRow : LinearLayout(this@OverlayCard.context) {
        private val name = label("", 15f, mainText).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        private val definition = label("", 12f, secondaryText).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        private var entry: WordEntry? = null

        init {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = context.dp(44)
            val text = LinearLayout(context).apply {
                orientation = VERTICAL
                addView(name); addView(definition)
                setOnClickListener {
                    entry?.let { word -> switchPanel(false, false); choose(word) }
                }
            }
            addView(text, LayoutParams(0, -2, 1f))
            addView(context.action("×", "删除收藏") { entry?.let { removeFavorite(it) } })
        }

        fun bind(item: WordEntry) {
            entry = item
            name.text = item.word
            definition.text = item.translation.replace('\n', ' ')
        }
    }

    private fun label(value: String, size: Float, color: Int) = TextView(context).apply {
        text = value; textSize = size; setTextColor(color)
    }

    private fun toast(message: String, long: Boolean = false) {
        Toast.makeText(context.applicationContext, message, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }
}
