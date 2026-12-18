package com.loony.bodokeyboard

import android.content.ClipboardManager
import android.content.SharedPreferences
import android.icu.text.BreakIterator
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.lifecycle.*
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.loony.bodokeyboard.data.KeyboardMode
import com.loony.bodokeyboard.viewmodel.KeyboardViewModel
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat

private val TRAILING_WORD_RE = Regex("""\S+$""")

class BodoIME : InputMethodService(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle:           Lifecycle         get() = lifecycleRegistry
    override val viewModelStore:      ViewModelStore    get() = store
    override val savedStateRegistry:  SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    // Obtained through the store (not constructed directly) so store.clear()
    // in onDestroy runs onCleared() and cancels viewModelScope.
    private val viewModel: KeyboardViewModel by lazy {
        ViewModelProvider(this)[KeyboardViewModel::class.java]
    }
    private lateinit var prefs: SharedPreferences
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
        when (key) {
            "haptic" -> viewModel.hapticEnabled.value             = p.getBoolean("haptic", true)
            "sound"  -> viewModel.soundEnabled.value              = p.getBoolean("sound", false)
            "height" -> viewModel.keyboardHeightMultiplier.floatValue  = p.getFloat("height", 1.0f)
            "suggestions" -> {
                viewModel.suggestionsEnabled.value = p.getBoolean("suggestions", true)
                refreshSuggestions()
            }
            "learn_words" -> viewModel.learnWordsEnabled = p.getBoolean("learn_words", true)
            "auto_caps"   -> viewModel.autoCapsEnabled   = p.getBoolean("auto_caps", true)
            "double_space_period" -> viewModel.doubleSpacePeriodEnabled = p.getBoolean("double_space_period", true)
            "popup_preview" -> viewModel.popupPreviewEnabled.value = p.getBoolean("popup_preview", true)
            "show_hints"    -> viewModel.showHintsEnabled.value    = p.getBoolean("show_hints", true)
        }
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        viewModel.initDatabase(this)
        viewModel.initEmojiPrefs(this)
        prefs = getSharedPreferences("keyboard_settings", MODE_PRIVATE)
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        loadSettings()
        loadWordLists()
        // Check which emoji this phone can draw before the emoji panel opens.
        com.loony.bodokeyboard.ui.emoji.EmojiSupport.warmUp()
    }

    private fun loadSettings() {
        viewModel.hapticEnabled.value            = prefs.getBoolean("haptic", true)
        viewModel.soundEnabled.value             = prefs.getBoolean("sound", false)
        viewModel.keyboardHeightMultiplier.floatValue = prefs.getFloat("height", 1.0f)
        viewModel.suggestionsEnabled.value       = prefs.getBoolean("suggestions", true)
        viewModel.learnWordsEnabled              = prefs.getBoolean("learn_words", true)
        viewModel.autoCapsEnabled                = prefs.getBoolean("auto_caps", true)
        viewModel.doubleSpacePeriodEnabled       = prefs.getBoolean("double_space_period", true)
        viewModel.popupPreviewEnabled.value      = prefs.getBoolean("popup_preview", true)
        viewModel.showHintsEnabled.value         = prefs.getBoolean("show_hints", true)
    }

    private fun loadWordLists() {
        viewModel.setWordLists(
            bodo    = readAsset("bodo_words.txt"),
            english = readAsset("english_words.txt")
        )
    }

    private fun readAsset(filename: String): List<String> = try {
        assets.open(filename).bufferedReader().readLines()
            .map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
    } catch (_: Exception) { emptyList() }

    // ── View ──────────────────────────────────────────────────────────────────

    override fun onCreateInputView(): View {
        window?.window?.let { win ->
            WindowCompat.setDecorFitsSystemWindows(win, false)
            win.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            @Suppress("DEPRECATION")
            win.navigationBarColor = android.graphics.Color.TRANSPARENT
            // Android still paints a semi-transparent black scrim over a
            // transparent nav bar by default (for legibility over arbitrary
            // app content) — without disabling it, that scrim reads as a
            // visibly darker strip than our own KbBg behind it.
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                win.isNavigationBarContrastEnforced = false
            }
        }

        val root = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                KeyboardScreen(
                    viewModel   = viewModel,
                    onKeyClick  = { key -> handleKeyClick(key) },
                    onSuggestionClick = { word -> handleSuggestion(word) },
                    onSpaceDrag = { delta -> moveCursor(delta) }
                )
            }
        }
        root.addView(composeView)
        root.setViewTreeLifecycleOwner(this)
        root.setViewTreeViewModelStoreOwner(this)
        root.setViewTreeSavedStateRegistryOwner(this)
        window?.window?.decorView?.let { dv ->
            dv.setViewTreeLifecycleOwner(this)
            dv.setViewTreeViewModelStoreOwner(this)
            dv.setViewTreeSavedStateRegistryOwner(this)
        }
        return root
    }

    override fun onStartInput(info: EditorInfo?, restarting: Boolean) {
        super.onStartInput(info, restarting)
        // Runs on every editor bind, even when the input view itself doesn't
        // toggle (e.g. focus moves between two fields in the same screen) —
        // onStartInputView is not guaranteed to re-fire in that case, so this
        // is the only reliable place to flush stale state from the old field.
        viewModel.updateEditorInfo(info)
        commitAndClearTranslit()
    }

    override fun onFinishInput() {
        super.onFinishInput()
        commitAndClearTranslit()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        loadSettings()
        // Picks up "Clear learned words" and rules learned in the Try It screen.
        viewModel.reloadLearnedRules()
        viewModel.updateEditorInfo(info)
        commitAndClearTranslit()
        checkAutoCap(currentInputConnection ?: return)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        // Flush pending translit buffer when leaving the field
        commitAndClearTranslit()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int,
        newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        val ic = currentInputConnection ?: return
        if (viewModel.isTranslitMode()) {
            // The cursor left the composing word (tap elsewhere, select text):
            // keep the Devanagari already shown and start a fresh word, rather
            // than letting the next key rewrite text at the old position.
            if (viewModel.translitBuffer.value.isNotEmpty() &&
                (newSelStart != newSelEnd || newSelStart != candidatesEnd) &&
                !cursorStillAfterComposing(ic)) {
                viewModel.clearTranslitBuffer()
                ic.finishComposingText()
            }
            refreshTranslitSuggestions(ic)
            return
        }
        val textBefore = ic.getTextBeforeCursor(20, 0)?.toString() ?: ""
        val word = textBefore.split(" ", "\n").lastOrNull() ?: ""
        viewModel.updateSuggestions(word)
    }

    override fun onDestroy() {
        super.onDestroy()
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        if (!isFullscreenMode) outInsets.contentTopInsets = outInsets.visibleTopInsets
    }

    // ── Key handling ──────────────────────────────────────────────────────────

    private var lastSpaceTime = 0L

    private fun handleKeyClick(key: String) {
        val ic = currentInputConnection ?: return

        // Double-space-for-period only counts two *consecutive* space taps;
        // any other key in between ("I am a cat" typed fast) breaks the pair.
        if (key != "SPACE") lastSpaceTime = 0L

        if (viewModel.soundEnabled.value) {
            (getSystemService(AUDIO_SERVICE) as AudioManager)
                .playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD)
        }

        // Rich Content (GIF) handling
        if (key.startsWith("content://")) {
            handleGifCommit(key.toUri())
            return
        }

        // GIF handling (fallback or legacy)
        if (key.startsWith("http")) {
            ic.commitText(key, 1)
            return
        }

        // Route all printable characters through transliteration when in TRANSLIT mode
        if (viewModel.isTranslitMode() && (key.length == 1 && key[0].isLetter() || key == "_")) {
            handleTranslitChar(key[0])
            checkAutoCap(ic)
            return
        }

        when (key) {
            "BACKSPACE" -> {
                if (viewModel.isTranslitMode() && viewModel.translitBuffer.value.isNotEmpty()) {
                    // Remove last Latin keystroke; show the updated Devanagari as composing
                    val newDev = viewModel.translitBackspace()
                    ic.setComposingText(newDev, 1)
                } else if (!ic.getSelectedText(0).isNullOrEmpty()) {
                    // Text is selected: delete the selection, not the char before it
                    ic.commitText("", 1)
                } else {
                    ic.deleteSurroundingText(codeUnitsForBackspace(ic), 0)
                }
                checkAutoCap(ic)
            }

            "BACKSPACE_WORD" -> {
                if (viewModel.isTranslitMode() && viewModel.translitBuffer.value.isNotEmpty()) {
                    // Clear entire translit buffer first
                    viewModel.clearTranslitBuffer()
                    ic.setComposingText("", 1)
                } else {
                    val before = ic.getTextBeforeCursor(100, 0)?.toString() ?: return
                    if (before.isEmpty()) return
                    ic.deleteSurroundingText(wordDeleteLength(before), 0)
                }
            }

            "SPACE" -> {
                val now = System.currentTimeMillis()
                // Flush any pending translit buffer first, whichever branch runs below —
                // otherwise a double-tap-to-period can replace the visible composing
                // text while the buffer still holds the stale Latin keystrokes.
                if (viewModel.isTranslitMode()) {
                    val flushed = viewModel.flushTranslit()
                    if (flushed.isNotEmpty()) ic.commitText(flushed, 1)
                }
                if (viewModel.doubleSpacePeriodEnabled && now - lastSpaceTime < 300L) {
                    // Double tap space -> end the sentence: "।" after Bodo, "." otherwise
                    val before = ic.getTextBeforeCursor(2, 0)?.toString() ?: ""
                    val prev = if (before.length >= 2 && before.endsWith(" ")) before[before.length - 2] else null
                    if (prev != null && endsWord(prev)) {
                        ic.deleteSurroundingText(1, 0)
                        ic.commitText(if (isDevanagari(prev)) "। " else ". ", 1)
                    } else {
                        ic.commitText(" ", 1)
                    }
                } else {
                    ic.commitText(" ", 1)
                }
                lastSpaceTime = now
                viewModel.updateSuggestions("")
                checkAutoCap(ic)
            }

            "ENTER" -> {
                if (viewModel.isTranslitMode()) commitAndClearTranslit()
                
                val actionId = viewModel.imeAction.value
                val inputType = viewModel.editorInfo?.inputType ?: 0
                val isMultiLine = (inputType and EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE) != 0

                if (!isMultiLine && actionId != EditorInfo.IME_ACTION_NONE && actionId != EditorInfo.IME_ACTION_UNSPECIFIED) {
                    ic.performEditorAction(actionId)
                } else {
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
                }
                
                viewModel.updateSuggestions("")
                checkAutoCap(ic)
            }

            "PASTE" -> {
                commitAndClearTranslit()
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                // An empty clip (itemCount == 0) made getItemAt(0) throw; and
                // coerceToText also handles URI/intent clips, not just plain text.
                val clip = clipboard.primaryClip
                val text = if (clip != null && clip.itemCount > 0)
                    clip.getItemAt(0).coerceToText(this)?.toString() else null
                if (!text.isNullOrEmpty()) ic.commitText(text, 1)
            }

            "SHIFT" -> viewModel.toggleShift()
            "SYM"   -> viewModel.toggleSymbols()
            "SYM_PAGE", "1234" -> viewModel.toggleSymbolsPage()

            "ABC" -> {
                if (viewModel.keyboardMode.value == KeyboardMode.EMOJI || 
                    viewModel.keyboardMode.value == KeyboardMode.GIF ||
                    viewModel.keyboardMode.value == KeyboardMode.NUMERIC) {
                    viewModel.setMode(KeyboardMode.ENGLISH)
                } else {
                    viewModel.resetSymbols()
                }
            }

            "SWITCH_BODO" -> {
                commitAndClearTranslit()
                viewModel.setMode(KeyboardMode.BODO)
            }

            "SWITCH_EN" -> {
                commitAndClearTranslit()
                viewModel.setMode(KeyboardMode.ENGLISH)
            }

            "TRANSLIT_TOGGLE" -> {
                commitAndClearTranslit()
                val next = if (viewModel.keyboardMode.value == KeyboardMode.TRANSLIT)
                    KeyboardMode.ENGLISH else KeyboardMode.TRANSLIT
                viewModel.setMode(next)
            }

            "EMOJI_SWITCH" -> {
                commitAndClearTranslit()
                viewModel.setMode(KeyboardMode.EMOJI)
            }

            "SUGGESTION_TOGGLE" -> {
                // Saved to the same setting as Settings → Suggestions, so the two
                // stay in sync; prefListener applies it and refreshes the strip.
                prefs.edit { putBoolean("suggestions", !viewModel.suggestionsEnabled.value) }
            }

            "GIF_SWITCH" -> {
                commitAndClearTranslit()
                viewModel.setMode(KeyboardMode.GIF)
            }

            "SETTINGS_OPEN" -> {
                val intent = android.content.Intent(this, MainActivity::class.java)
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            }

            "COLLAPSE" -> requestHideSelf(0)

            else -> {
                if (viewModel.isTranslitMode()) {
                    // Non-letter key in translit mode (punctuation, numbers):
                    // flush pending buffer then commit the key as-is
                    val flushed = viewModel.flushTranslit()
                    if (flushed.isNotEmpty()) ic.commitText(flushed, 1)
                    ic.commitText(key, 1)
                } else {
                    ic.commitText(key, 1)
                    viewModel.autoResetShift()
                }
                checkAutoCap(ic)
            }
        }
    }

    private fun handleGifCommit(uri: android.net.Uri) {
        val ic = currentInputConnection ?: return
        val editorInfo = currentInputEditorInfo ?: return

        // Check if the target app supports GIF
        val mimeTypes = EditorInfoCompat.getContentMimeTypes(editorInfo)
        val gifSupported = mimeTypes.any { it == "image/gif" }

        if (gifSupported) {
            val inputContentInfo = InputContentInfoCompat(
                uri,
                android.content.ClipDescription("GIF", arrayOf("image/gif")),
                null // linkUri
            )
            InputConnectionCompat.commitContent(
                ic,
                editorInfo,
                inputContentInfo,
                InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,
                null // opts
            )
        } else {
            android.widget.Toast.makeText(this, "This field doesn't support GIFs", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * True if [c] can end a word, so a double space after it ends the sentence.
     * Devanagari words usually end in a vowel sign (ा, ि, ं…), which is a
     * combining mark rather than a letter; Bodo words can end in an apostrophe (बर').
     */
    private fun endsWord(c: Char): Boolean = c.isLetterOrDigit() || c == '\'' ||
        Character.getType(c).let {
            it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt()
        }

    private fun isDevanagari(c: Char): Boolean = c in '\u0900'..'\u097F' ||
        // An apostrophe ending a Bodo word: decide by the letter before it.
        (c == '\'' && currentInputConnection?.getTextBeforeCursor(3, 0)
            ?.firstOrNull()?.let { it in '\u0900'..'\u097F' } == true)

    /**
     * How many UTF-16 units word-delete removes from the end of [before]:
     * a trailing newline on its own; otherwise trailing spaces plus the word
     * before them, stopping at any whitespace (spaces, tabs or newlines).
     */
    private fun wordDeleteLength(before: String): Int {
        if (before.endsWith('\n')) return 1
        var i = before.length
        while (i > 0 && before[i - 1].isWhitespace() && before[i - 1] != '\n') i--
        while (i > 0 && !before[i - 1].isWhitespace()) i--
        return (before.length - i).coerceAtLeast(1)
    }

    /**
     * Number of UTF-16 code units making up the single grapheme cluster (emoji, ZWJ
     * sequence, surrogate pair, etc.) immediately before the cursor, so backspace
     * deletes one whole visible character instead of splitting it.
     */
    private fun codeUnitsForBackspace(ic: InputConnection): Int {
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return 1
        if (before.isEmpty()) return 1
        val boundary = BreakIterator.getCharacterInstance().apply { setText(before) }
        boundary.last()
        val clusterStart = boundary.previous()
        return if (clusterStart == BreakIterator.DONE) 1 else before.length - clusterStart
    }

    /** True while shift is on because auto-capitalize turned it on (not the user). */
    private var autoShifted = false

    /**
     * Turn shift on when the field wants a capital here, and off again when an
     * auto-shift is no longer wanted. Follows the field's own TYPE_TEXT_FLAG_CAP_*
     * flags via getCursorCapsMode, so fields that don't ask for capitals
     * (passwords, URLs, usernames) never get one.
     *
     * English only: in transliteration, capitals are different letters
     * (I → य, O → व), so an automatic shift would change what gets typed.
     */
    private fun checkAutoCap(ic: InputConnection) {
        val inputType = currentInputEditorInfo?.inputType ?: 0
        val shouldCap = viewModel.autoCapsEnabled &&
            viewModel.keyboardMode.value == KeyboardMode.ENGLISH &&
            !viewModel.isPasswordField &&
            inputType != 0 &&
            ic.getCursorCapsMode(inputType) != 0

        if (viewModel.isCapsLock.value) { autoShifted = false; return }
        if (shouldCap && !viewModel.isShifted.value) {
            viewModel.setShift(true)
            autoShifted = true
        } else if (!shouldCap && autoShifted && viewModel.isShifted.value) {
            viewModel.setShift(false)
            autoShifted = false
        } else if (!viewModel.isShifted.value) {
            autoShifted = false
        }
    }

    /**
     * onUpdateSelection arrives asynchronously, so when typing fast it can
     * describe an edit from a keystroke or two ago (e.g. the space before the
     * current word). Ask the editor directly — those calls are answered after
     * our earlier edits are applied — whether the cursor still sits right after
     * the word being composed, with nothing selected.
     */
    private fun cursorStillAfterComposing(ic: InputConnection): Boolean {
        val pending = viewModel.translitEngine.flush(viewModel.translitBuffer.value)
        if (pending.isEmpty()) return false
        if (!ic.getSelectedText(0).isNullOrEmpty()) return false
        val before = ic.getTextBeforeCursor(pending.length, 0)?.toString() ?: return false
        return before == pending
    }

    /** Recompute the suggestion strip for the word before the cursor. */
    private fun refreshSuggestions() {
        val ic = currentInputConnection ?: return
        val textBefore = ic.getTextBeforeCursor(20, 0)?.toString() ?: ""
        viewModel.updateSuggestions(textBefore.split(" ", "\n").lastOrNull() ?: "")
    }

    // ── Transliteration helpers ───────────────────────────────────────────────

    /**
     * Feed [char] through the engine, apply the result to the InputConnection:
     *   - Committed text → [commitText] (clears the composing region implicitly)
     *   - Pending text   → [setComposingText] (shown underlined in the field)
     */
    private fun handleTranslitChar(char: Char) {
        val ic = currentInputConnection ?: return
        // Case is significant: I→य, O→व, NG→ङ, Th→ठ, S→श, etc.
        val result = viewModel.feedTranslit(char)

        if (result.commit.isNotEmpty()) {
            ic.commitText(result.commit, 1)
            ic.setComposingText(result.pending, 1)
        } else {
            ic.setComposingText(result.pending, 1)
        }

        refreshTranslitSuggestions(ic)
        viewModel.autoResetShift()
    }

    /**
     * Update suggestions from the Devanagari text before the cursor.
     * With the new engine, composing text is already Devanagari, so
     * getTextBeforeCursor returns a pure Devanagari string — no stripping needed.
     */
    private fun refreshTranslitSuggestions(ic: android.view.inputmethod.InputConnection) {
        val raw  = ic.getTextBeforeCursor(50, 0)?.toString() ?: ""
        val word = raw.split(" ", "\n").lastOrNull() ?: ""
        viewModel.updateSuggestions(word)
    }

    /**
     * Force-flush the translit buffer to the InputConnection and clear it.
     * Safe to call even when the buffer is empty or IC is null.
     */
    private fun commitAndClearTranslit() {
        if (viewModel.translitBuffer.value.isEmpty()) return
        val ic = currentInputConnection ?: run {
            viewModel.clearTranslitBuffer()
            return
        }
        val text = viewModel.flushTranslit()
        if (text.isNotEmpty()) ic.commitText(text, 1)
    }

    private fun handleSuggestion(word: String) {
        val ic = currentInputConnection ?: return
        val pendingLatin = viewModel.translitBuffer.value

        // If user picked a Bodo word while typing Latin, 'Train' the system
        if (pendingLatin.isNotEmpty()) {
            viewModel.learnTransliteration(pendingLatin, word)
        }

        // 1. Clear any pending translit state (Latin composing text)
        viewModel.clearTranslitBuffer()
        ic.setComposingText("", 1)

        // 2. Identify the word-part to replace (the word currently being typed)
        val before = ic.getTextBeforeCursor(50, 0)?.toString() ?: ""
        // Matches any non-whitespace characters at the end of the string
        val lastWordMatch = TRAILING_WORD_RE.find(before)

        if (lastWordMatch != null) {
            ic.deleteSurroundingText(lastWordMatch.value.length, 0)
        }

        // 3. Commit the suggestion followed by a space
        ic.commitText("$word ", 1)
        
        // 4. Reset suggestions for the next word
        viewModel.updateSuggestions("")
    }

    // ── Cursor movement ───────────────────────────────────────────────────────

    private fun moveCursor(delta: Int) {
        val ic = currentInputConnection ?: return
        // Finish the word being transliterated before the cursor leaves it.
        commitAndClearTranslit()
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0) ?: return
        // selectionStart is relative to startOffset (the extracted text may be
        // only a window of a long document); setSelection wants absolute offsets.
        val text   = extracted.text?.toString() ?: return
        // Step by whole characters (grapheme clusters), so the cursor never
        // lands inside an emoji, a surrogate pair or a letter + vowel sign.
        val boundaries = BreakIterator.getCharacterInstance().apply { setText(text) }
        var pos = extracted.selectionStart.coerceIn(0, text.length)
        repeat(kotlin.math.abs(delta)) {
            val next = if (delta > 0) boundaries.following(pos) else boundaries.preceding(pos)
            if (next == BreakIterator.DONE) return@repeat
            pos = next
        }
        val newPos = extracted.startOffset + pos
        ic.setSelection(newPos, newPos)
    }
}
