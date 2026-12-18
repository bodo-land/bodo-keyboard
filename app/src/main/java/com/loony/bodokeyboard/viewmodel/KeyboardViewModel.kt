package com.loony.bodokeyboard.viewmodel

import android.content.Context
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.loony.bodokeyboard.data.KeyboardMode
import com.loony.bodokeyboard.data.GifResult
import com.loony.bodokeyboard.data.GiphyResponse
import com.loony.bodokeyboard.transliteration.BodoTranslitMappings
import com.loony.bodokeyboard.transliteration.TransliterationDatabase
import com.loony.bodokeyboard.transliteration.TransliterationEngine
import com.loony.bodokeyboard.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import androidx.lifecycle.viewModelScope
import java.io.File
import androidx.core.content.FileProvider
import androidx.core.content.edit

/**
 * Holds all keyboard state and drives UI recomposition via Compose State.
 */
class KeyboardViewModel : ViewModel() {

    private var db: TransliterationDatabase? = null

    fun initDatabase(context: Context) {
        if (db != null) return
        db = TransliterationDatabase.getInstance(context)
        // Opening/seeding SQLite is disk I/O; keep it off the main thread.
        viewModelScope.launch(Dispatchers.IO) { refreshEngineRules() }
    }

    /**
     * Re-read learned rules into this view model's engine. Called each time the
     * keyboard opens, so "Clear learned words" (run from Settings, which has its
     * own view model and engine) reaches the running keyboard.
     */
    fun reloadLearnedRules() {
        if (db == null) return
        viewModelScope.launch(Dispatchers.IO) { refreshEngineRules() }
    }

    /** Only "stable" (usage_count >= 3) rules become engine overrides — a single
     *  mis-tap shouldn't permanently hijack a word's default transliteration. */
    private fun refreshEngineRules() {
        val stableRules = db?.getStableRules() ?: emptyMap()
        translitEngine.updateRules(stableRules)
    }

    // ── Layout state ──────────────────────────────────────────────────────────

    private val _isShifted  = mutableStateOf(false)
    val isShifted:  State<Boolean> = _isShifted

    private val _isCapsLock = mutableStateOf(false)
    val isCapsLock: State<Boolean> = _isCapsLock

    private val _isSymbols  = mutableStateOf(false)
    val isSymbols:  State<Boolean> = _isSymbols

    private val _isSymbols2 = mutableStateOf(false)
    val isSymbols2: State<Boolean> = _isSymbols2

    private val _keyboardMode = mutableStateOf(KeyboardMode.ENGLISH)
    val keyboardMode: State<KeyboardMode> = _keyboardMode
    private var lastTextMode = KeyboardMode.ENGLISH

    // ── Emoji panel ───────────────────────────────────────────────────────────

    val recentEmojis = mutableStateListOf<String>()
    private var prefs: android.content.SharedPreferences? = null

    fun initEmojiPrefs(context: Context) {
        prefs = context.getSharedPreferences("emoji_prefs", Context.MODE_PRIVATE)
        val saved = prefs?.getString("recent_emojis", "") ?: ""
        if (saved.isNotEmpty()) {
            recentEmojis.clear()
            recentEmojis.addAll(saved.split(","))
        }
    }

    fun addRecentEmoji(emoji: String) {
        recentEmojis.remove(emoji)
        recentEmojis.add(0, emoji)
        if (recentEmojis.size > 35) recentEmojis.removeAt(recentEmojis.size - 1)
        
        prefs?.edit { putString("recent_emojis", recentEmojis.joinToString(",")) }
    }

    // ── GIF panel ─────────────────────────────────────────────────────────────

    private val _gifs = mutableStateOf<List<GifResult>>(emptyList())
    val gifs: State<List<GifResult>> = _gifs

    private val _isGifLoading = mutableStateOf(false)
    val isGifLoading: State<Boolean> = _isGifLoading

    private val _gifError = mutableStateOf(false)
    val gifError: State<Boolean> = _gifError

    private var gifSearchJob: Job? = null
    private var lastGifQuery: String = ""

    private companion object {
        const val NETWORK_TIMEOUT_MS = 10_000
        val GIPHY_JSON = Json { ignoreUnknownKeys = true }
        /** The GIF cache is trimmed back under this, least recently used first. */
        const val GIF_CACHE_MAX_BYTES = 20L * 1024 * 1024
    }

    fun searchGifs(query: String) {
        lastGifQuery = query
        gifSearchJob?.cancel()

        // Runs on Main so every Compose state write below happens on the UI
        // thread; only the blocking network call hops to IO.
        gifSearchJob = viewModelScope.launch {
            if (query.isNotEmpty()) {
                delay(500) // Debounce for search
            }
            _isGifLoading.value = true
            _gifError.value = false
            try {
                // null = non-200 response
                val results = withContext(Dispatchers.IO) { fetchGifs(query) }
                if (results != null) _gifs.value = results else _gifError.value = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                _gifError.value = true
            } finally {
                // A superseded search must not clear the newer one's spinner.
                if (coroutineContext.isActive) _isGifLoading.value = false
            }
        }
    }

    /** Blocking Giphy request; call on [Dispatchers.IO]. */
    private fun fetchGifs(query: String): List<GifResult>? {
        val apiKey = BuildConfig.GIPHY_API_KEY
        val urlString = if (query.isEmpty()) {
            "https://api.giphy.com/v1/gifs/trending?api_key=$apiKey&limit=20&rating=g"
        } else {
            // Encode, or "&", "#", "?" and non-Latin text break the request.
            val q = URLEncoder.encode(query, "UTF-8")
            "https://api.giphy.com/v1/gifs/search?api_key=$apiKey&q=$q&limit=20&rating=g"
        }
        val connection = URL(urlString).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = NETWORK_TIMEOUT_MS
            connection.readTimeout = NETWORK_TIMEOUT_MS
            connection.requestMethod = "GET"
            if (connection.responseCode != 200) return null
            val jsonString = connection.inputStream.bufferedReader().use { it.readText() }
            return GIPHY_JSON.decodeFromString<GiphyResponse>(jsonString).data.map {
                GifResult(
                    id = it.id,
                    url = it.images.fixed_height.url,
                    previewUrl = it.images.preview_gif.url
                )
            }
        } finally {
            connection.disconnect()
        }
    }

    /** Retries the most recent search/trending fetch after a failure. */
    fun retryGifs() = searchGifs(lastGifQuery)

    /** Downloads a GIF to the cache directory and returns a content URI for sharing. */
    fun downloadGif(context: Context, gifUrl: String, onResult: (android.net.Uri?) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val uri = try {
                val cacheDir = File(context.cacheDir, "gifs").apply { mkdirs() }
                // Name by a hash of the URL: no collisions, no invalid characters.
                val fileName = java.util.UUID.nameUUIDFromBytes(gifUrl.toByteArray()).toString() + ".gif"
                val file = File(cacheDir, fileName)

                if (file.exists()) {
                    file.setLastModified(System.currentTimeMillis()) // mark as recently used
                } else if (downloadTo(gifUrl, file)) {
                    trimGifCache(cacheDir, keep = file)
                }

                if (file.exists()) {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                } else null
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
            withContext(Dispatchers.Main) { onResult(uri) }
        }
    }

    /**
     * Download [url] into [dest]. Writes to a temporary file and renames it
     * only when the whole body arrived, so a failed or cut-off download never
     * leaves a broken GIF that would be served from the cache forever.
     */
    private fun downloadTo(url: String, dest: File): Boolean {
        val tmp = File(dest.parentFile, dest.name + ".part")
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = NETWORK_TIMEOUT_MS
            connection.readTimeout = NETWORK_TIMEOUT_MS
            if (connection.responseCode != 200) return false
            connection.inputStream.use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            }
            return tmp.length() > 0 && tmp.renameTo(dest)
        } finally {
            connection.disconnect()
            tmp.delete() // no-op after a successful rename
        }
    }

    /** Delete the least recently used GIFs until the cache is under its limit. */
    private fun trimGifCache(dir: File, keep: File) {
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        // ".part" files older than a minute were left by interrupted downloads;
        // newer ones may belong to a download still in progress.
        val staleBefore = System.currentTimeMillis() - 60_000
        files.filter { it.name.endsWith(".part") && it.lastModified() < staleBefore }.forEach { it.delete() }
        val gifs = files.filter { it.name.endsWith(".gif") }.sortedBy { it.lastModified() }
        var total = gifs.sumOf { it.length() }
        for (f in gifs) {
            if (total <= GIF_CACHE_MAX_BYTES) break
            if (f == keep) continue
            total -= f.length()
            f.delete()
        }
    }

    // ── Transliteration ───────────────────────────────────────────────────────

    val translitEngine: TransliterationEngine by lazy { TransliterationEngine() }

    private val _translitBuffer = mutableStateOf("")
    val translitBuffer: State<String> = _translitBuffer

    fun isTranslitMode(): Boolean = _keyboardMode.value == KeyboardMode.TRANSLIT

    fun feedTranslit(char: Char): TransliterationEngine.Result {
        val result = translitEngine.feed(_translitBuffer.value, char)
        _translitBuffer.value = _translitBuffer.value + char
        return result
    }

    fun translitBackspace(): String {
        val newLatin = translitEngine.backspace(_translitBuffer.value)
        _translitBuffer.value = newLatin
        return translitEngine.flush(newLatin)
    }

    fun flushTranslit(): String {
        val committed = translitEngine.flush(_translitBuffer.value)
        _translitBuffer.value = ""
        return committed
    }

    fun clearTranslitBuffer() {
        _translitBuffer.value = ""
    }

    // ── Preferences ───────────────────────────────────────────────────────────

    val hapticEnabled            = mutableStateOf(true)
    val soundEnabled             = mutableStateOf(false)
    val keyboardHeightMultiplier = mutableFloatStateOf(1.0f)
    val suggestionsEnabled       = mutableStateOf(true)
    /** "Learn new words" setting; when off, picked suggestions are never stored. */
    var learnWordsEnabled        = true
    /** "Auto-capitalize" setting. */
    var autoCapsEnabled          = true
    /** "Double-space for period" setting. */
    var doubleSpacePeriodEnabled = true
    /** "Popup on keypress" setting. */
    val popupPreviewEnabled      = mutableStateOf(true)
    /** "Show key hints" setting: the small digits on the top letter row. */
    val showHintsEnabled         = mutableStateOf(true)

    // ── Editor info ───────────────────────────────────────────────────────────

    private val _imeAction    = mutableIntStateOf(EditorInfo.IME_ACTION_DONE)
    val imeAction: State<Int> = _imeAction

    private val _isEmailField = mutableStateOf(false)
    val isEmailField: State<Boolean> = _isEmailField

    /** True for password fields: nothing typed there may be shown or learned. */
    var isPasswordField = false
        private set

    /** True when the field forbids suggestions (password, or TYPE_TEXT_FLAG_NO_SUGGESTIONS). */
    var fieldBlocksSuggestions = false
        private set

    /** Set while a password field has temporarily switched us to English. */
    private var forcedLatinForPassword = false

    private var _editorInfo: EditorInfo? = null
    val editorInfo: EditorInfo? get() = _editorInfo

    fun updateEditorInfo(info: EditorInfo?) {
        _editorInfo = info
        val imeOptions = info?.imeOptions ?: 0
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        _imeAction.intValue = when {
            // The app asked for Enter to insert a newline, not run its action.
            (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0 -> EditorInfo.IME_ACTION_NONE
            action == EditorInfo.IME_ACTION_UNSPECIFIED -> EditorInfo.IME_ACTION_DONE
            else -> action
        }

        val inputType = info?.inputType ?: 0
        val baseType  = inputType and EditorInfo.TYPE_MASK_CLASS
        // The variation is a single value inside TYPE_MASK_VARIATION, not a set
        // of bit flags: testing bits made password/URL/name fields look like email.
        val variation = inputType and EditorInfo.TYPE_MASK_VARIATION
        val isText    = baseType == EditorInfo.TYPE_CLASS_TEXT

        _isEmailField.value = isText &&
            (variation == EditorInfo.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
             variation == EditorInfo.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)

        isPasswordField = (isText &&
            (variation == EditorInfo.TYPE_TEXT_VARIATION_PASSWORD ||
             variation == EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
             variation == EditorInfo.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
            (baseType == EditorInfo.TYPE_CLASS_NUMBER &&
             variation == EditorInfo.TYPE_NUMBER_VARIATION_PASSWORD)

        fieldBlocksSuggestions = isPasswordField ||
            (isText && (inputType and EditorInfo.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0)
        if (fieldBlocksSuggestions) {
            suggestionsJob?.cancel()
            _suggestions.value = emptyList()
        }

        if (baseType == EditorInfo.TYPE_CLASS_NUMBER || baseType == EditorInfo.TYPE_CLASS_PHONE) {
            _keyboardMode.value = KeyboardMode.NUMERIC
            forcedLatinForPassword = false
        } else if (isPasswordField) {
            // Passwords are typed in Latin: a Bodo or transliterated password
            // is almost never what the user meant. lastTextMode is left alone
            // so the next ordinary field gets the user's mode back.
            if (_keyboardMode.value != KeyboardMode.ENGLISH) {
                _keyboardMode.value = KeyboardMode.ENGLISH
                _translitBuffer.value = ""
                forcedLatinForPassword = true
            }
        } else if (_keyboardMode.value == KeyboardMode.NUMERIC || forcedLatinForPassword) {
            _keyboardMode.value = lastTextMode
            forcedLatinForPassword = false
        }
    }

    // ── Shift / CapsLock ──────────────────────────────────────────────────────

    private var lastShiftTime = 0L

    fun toggleShift() {
        val now = System.currentTimeMillis()
        when {
            _isCapsLock.value -> {
                _isCapsLock.value = false
                _isShifted.value  = false
            }
            _isShifted.value && (now - lastShiftTime) < 400L -> {
                _isCapsLock.value = true
            }
            else -> _isShifted.value = !_isShifted.value
        }
        lastShiftTime = now
    }

    fun setShift(shifted: Boolean) {
        _isShifted.value = shifted
    }

    fun autoResetShift() {
        if (_isShifted.value && !_isCapsLock.value) _isShifted.value = false
    }

    // ── Symbols / Mode ────────────────────────────────────────────────────────

    fun toggleSymbols() {
        if (_isSymbols.value) {
            resetSymbols()
        } else {
            _isSymbols.value = true
            _isSymbols2.value = false
        }
    }

    fun toggleSymbolsPage() {
        _isSymbols2.value = !_isSymbols2.value
    }

    fun resetSymbols() {
        _isSymbols.value = false
        _isSymbols2.value = false
    }

    fun setMode(mode: KeyboardMode) {
        _keyboardMode.value   = mode
        forcedLatinForPassword = false
        if (mode == KeyboardMode.BODO || mode == KeyboardMode.ENGLISH || mode == KeyboardMode.TRANSLIT) {
            lastTextMode = mode
        }
        _isSymbols.value      = false
        _isSymbols2.value     = false
        _isShifted.value      = false
        _isCapsLock.value     = false
        _translitBuffer.value = ""
    }

    // ── Word lists ────────────────────────────────────────────────────────────

    private var bodoWordList: List<String> = listOf(
        "बड'", "बर'", "बडलेण्ड", "बिथ'राय", "गोजोन्थों", "खालाम",
        "गोजोन", "नोगोर", "माव", "मोजां", "जोबोर", "हाबा",
        "थां", "आस", "बिबार", "गोलाव", "दाउ", "फिसाज",
        "गेलेब", "आलो", "बाथ्रा", "सोरां", "मानसि", "नैथि"
    )

    private var englishWordList: List<String> = listOf(
        "Bodo", "Keyboard", "English", "Hello", "World",
        "Good", "Thank", "Please", "Sorry", "Welcome"
    )

    fun setWordLists(bodo: List<String>, english: List<String>) {
        if (bodo.isNotEmpty())    bodoWordList    = bodo.map(BodoTranslitMappings::normalizeApostrophes)
        if (english.isNotEmpty()) englishWordList = english
        updateSuggestions("")
    }

    // ── Suggestions ───────────────────────────────────────────────────────────

    private val _suggestions   = mutableStateOf(listOf<String>())
    val suggestions: State<List<String>> = _suggestions

    private var suggestionsJob: Job? = null

    fun updateSuggestions(text: String) {
        suggestionsJob?.cancel()
        suggestionsJob = viewModelScope.launch {
            if (text.isNotEmpty()) delay(50)

            if (!suggestionsEnabled.value || fieldBlocksSuggestions) {
                _suggestions.value = emptyList()
                return@launch
            }

            val mode = _keyboardMode.value
            @Suppress("NAME_SHADOWING")
            val text = BodoTranslitMappings.normalizeApostrophes(text)
            if (text.isEmpty()) {
                // Starter words only make sense when typing Bodo.
                _suggestions.value =
                    if (mode == KeyboardMode.ENGLISH) emptyList() else bodoWordList.take(3)
                return@launch
            }

            val result = withContext(Dispatchers.Default) {
                val suggestionsList = mutableListOf<String>()
                val isDevanagari = text.any { it in 'ऀ'..'ॿ' }

                if (mode == KeyboardMode.ENGLISH && !isDevanagari) {
                    suggestionsList.add(text)
                    suggestionsList.addAll(englishCompletions(text))
                } else if (mode == KeyboardMode.TRANSLIT && !isDevanagari) {
                    suggestionsList.add(text)
                    val learned = withContext(Dispatchers.IO) {
                        db?.getLearnedRules(text.lowercase()) ?: emptyList()
                    }
                    learned.forEach { suggestionsList.add(it.second) }

                    val translitPrefix = translitEngine.flush(text.lowercase())
                    if (translitPrefix != text) {
                        suggestionsList.add(translitPrefix)
                        BodoTranslitMappings.LINGUISTIC_ALTERNATES.forEach { (primary, alt) ->
                            if (translitPrefix.endsWith(primary)) {
                                suggestionsList.add(
                                    translitPrefix.substring(0, translitPrefix.length - primary.length) + alt
                                )
                            }
                        }
                    }
                    val completions = bodoWordList.filter {
                        it.startsWith(translitPrefix) && it != translitPrefix
                    }.take(3)
                    suggestionsList.addAll(completions)
                } else {
                    val filtered = bodoWordList.filter { it.startsWith(text) }.take(3)
                    suggestionsList.addAll(filtered)
                    if (suggestionsList.isEmpty()) suggestionsList.addAll(bodoWordList.take(3))
                }

                suggestionsList.distinct().take(3)
            }

            _suggestions.value = result
        }
    }

    /**
     * Up to two English words starting with [typed] (case-insensitive), most
     * frequent first, written with the typed word's capitalisation so "Th"
     * offers "The" and "TH" offers "THE".
     */
    private fun englishCompletions(typed: String): List<String> {
        val lower = typed.lowercase()
        val allCaps = typed.length > 1 && typed.all { !it.isLetter() || it.isUpperCase() }
        val firstCap = typed.first().isUpperCase()
        return englishWordList.asSequence()
            .filter { it.length > typed.length && it.lowercase().startsWith(lower) }
            .map { word ->
                when {
                    allCaps  -> word.uppercase()
                    firstCap -> word.replaceFirstChar { it.uppercaseChar() }
                    else     -> word
                }
            }
            .take(2)
            .toList()
    }

    // ── Learning ──────────────────────────────────────────────────────────────

    fun clearLearnedWords() {
        viewModelScope.launch(Dispatchers.IO) {
            db?.clearAll()
            refreshEngineRules()
        }
    }

    fun learnTransliteration(latin: String, bodo: String) {
        if (latin.isEmpty() || bodo.isEmpty()) return
        // Never store anything typed in a password field, and respect the
        // "Learn new words" setting.
        if (!learnWordsEnabled || isPasswordField) return

        viewModelScope.launch(Dispatchers.IO) {
            // learn() skips pairs the engine already produces by default.
            db?.learn(latin.lowercase(), BodoTranslitMappings.normalizeApostrophes(bodo))
            refreshEngineRules()
        }
    }
}
