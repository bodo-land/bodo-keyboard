package com.loony.bodokeyboard.ui.preview

import android.content.ClipboardManager
import android.content.Context
import android.icu.text.BreakIterator
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.loony.bodokeyboard.KeyboardScreen
import com.loony.bodokeyboard.wordDeleteLength
import com.loony.bodokeyboard.data.KeyboardMode
import com.loony.bodokeyboard.ui.theme.DivLine
import com.loony.bodokeyboard.ui.theme.Surface1
import com.loony.bodokeyboard.ui.theme.TextPri
import com.loony.bodokeyboard.ui.theme.TextSec
import com.loony.bodokeyboard.viewmodel.KeyboardViewModel

/**
 * Interactive "Try it" preview screen — shows a live text field above a fully
 * functional keyboard. All key handling is local to this composable; nothing
 * is sent to any external InputConnection.
 */
@Composable
fun PreviewView() {
    val viewModel: KeyboardViewModel = viewModel()
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.initDatabase(context)
        val prefs = context.getSharedPreferences("keyboard_settings", Context.MODE_PRIVATE)
        viewModel.hapticEnabled.value            = prefs.getBoolean("haptic", true)
        viewModel.soundEnabled.value             = prefs.getBoolean("sound", false)
        viewModel.keyboardHeightMultiplier.floatValue = prefs.getFloat("height", 1.0f)
        viewModel.suggestionsEnabled.value       = prefs.getBoolean("suggestions", true)
        viewModel.popupPreviewEnabled.value      = prefs.getBoolean("popup_preview", true)
        viewModel.showHintsEnabled.value         = prefs.getBoolean("show_hints", true)
        viewModel.learnWordsEnabled              = prefs.getBoolean("learn_words", true)

        val bodoWords = try {
            context.assets.open("bodo_words.txt").bufferedReader().readLines()
                .map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        } catch (_: Exception) { emptyList() }
        val englishWords = try {
            context.assets.open("english_words.txt").bufferedReader().readLines()
                .map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        } catch (_: Exception) { emptyList() }
        viewModel.setWordLists(bodoWords, englishWords)
    }

    Column(Modifier.fillMaxSize()) {
        // ── Live preview text field ───────────────────────────────────────────
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Try the Bodo Keyboard below",
                    color    = TextSec,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp),
                    shape  = RoundedCornerShape(12.dp),
                    color  = Surface1,
                    border = BorderStroke(1.dp, DivLine)
                ) {
                    Box(Modifier.padding(16.dp)) {
                        if (text.isEmpty()) {
                            Text("Type something...", color = TextSec.copy(alpha = 0.5f))
                        }
                        Text(text, color = TextPri, fontSize = 18.sp)
                    }
                }
            }
        }

        // ── Keyboard ──────────────────────────────────────────────────────────
        KeyboardScreen(
            viewModel = viewModel,
            onKeyClick = { key -> handlePreviewKey(key, context, viewModel, text) { text = it } },
            onSuggestionClick = { word ->
                val lastBreak = text.indexOfLast { it == ' ' || it == '\n' }
                text = text.substring(0, lastBreak + 1) + word + " "
                viewModel.clearTranslitBuffer()
                viewModel.updateSuggestions("")
            }
        )
    }
}

/** Processes a key press in the preview screen, updating [text] via [onTextChange]. */
private fun handlePreviewKey(
    key: String,
    context: Context,
    viewModel: KeyboardViewModel,
    text: String,
    onTextChange: (String) -> Unit
) {
    // The text after this key, so suggestions below use it rather than the
    // text from before the key press (which made them lag one keystroke).
    var current = text
    fun set(newText: String) { current = newText; onTextChange(newText) }

    // In transliteration the pending word is already on screen as Devanagari
    // (it equals flush() of the buffer), so finishing it only clears the
    // buffer; appending the flushed text would type the word twice.
    fun finishTranslit() { if (viewModel.isTranslitMode()) viewModel.flushTranslit() }

    when (key) {
        "BACKSPACE" -> {
            if (viewModel.isTranslitMode() && viewModel.translitBuffer.value.isNotEmpty()) {
                // Replace the Devanagari shown for the old buffer with the new one.
                val shown = viewModel.translitEngine.flush(viewModel.translitBuffer.value)
                val newDev = viewModel.translitBackspace()
                set(current.dropLast(shown.length) + newDev)
            } else if (current.isNotEmpty()) {
                set(current.dropLast(lastGraphemeLength(current)))
            }
        }
        "BACKSPACE_WORD" -> {
            if (viewModel.isTranslitMode() && viewModel.translitBuffer.value.isNotEmpty()) {
                // Drop the whole word being transliterated.
                val shown = viewModel.translitEngine.flush(viewModel.translitBuffer.value)
                viewModel.clearTranslitBuffer()
                set(current.dropLast(shown.length))
            } else {
                set(current.dropLast(wordDeleteLength(current)))
            }
        }
        "SPACE" -> { finishTranslit(); set("$current ") }
        "ENTER" -> { finishTranslit(); set(current + "\n") }
        "SHIFT"      -> viewModel.toggleShift()
        "SYM"        -> viewModel.toggleSymbols()
        "SYM_PAGE", "1234" -> viewModel.toggleSymbolsPage()
        "ABC" -> {
            if (viewModel.keyboardMode.value == KeyboardMode.EMOJI ||
                viewModel.keyboardMode.value == KeyboardMode.GIF) {
                viewModel.setMode(KeyboardMode.ENGLISH)
            } else {
                viewModel.resetSymbols()
            }
        }
        "SWITCH_BODO" -> { finishTranslit(); viewModel.setMode(KeyboardMode.BODO) }
        "SWITCH_EN"   -> { finishTranslit(); viewModel.setMode(KeyboardMode.ENGLISH) }
        "TRANSLIT_TOGGLE" -> {
            val wasTranslit = viewModel.isTranslitMode()
            finishTranslit()
            viewModel.setMode(if (wasTranslit) KeyboardMode.ENGLISH else KeyboardMode.TRANSLIT)
        }
        "EMOJI_SWITCH" -> { finishTranslit(); viewModel.setMode(KeyboardMode.EMOJI) }
        "GIF_SWITCH"   -> { finishTranslit(); viewModel.setMode(KeyboardMode.GIF) }
        "SETTINGS_OPEN" -> { /* handled by parent tab navigation */ }
        // There is no keyboard window to collapse inside the app itself.
        "COLLAPSE" -> {}
        "SUGGESTION_TOGGLE" -> {
            viewModel.suggestionsEnabled.value = !viewModel.suggestionsEnabled.value
        }
        "PASTE" -> {
            finishTranslit()
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = clipboard.primaryClip
            val pasted = if (clip != null && clip.itemCount > 0)
                clip.getItemAt(0).coerceToText(context)?.toString().orEmpty() else ""
            set(current + pasted)
        }
        else -> {
            // A picked GIF arrives as a content:// (or http) URI; the plain-text
            // preview can't show it, so drop it rather than typing the URI.
            if (key.startsWith("content://") || key.startsWith("http")) return
            if (viewModel.isTranslitMode() && (key.length == 1 && key[0].isLetter() || key == "_")) {
                // Swap the Devanagari shown for the buffer so far for the new
                // rendering (it can change length: "b" → ब, "ba" → बा).
                val shown = viewModel.translitEngine.flush(viewModel.translitBuffer.value)
                val result = viewModel.feedTranslit(key[0])
                set(current.dropLast(shown.length) + result.pending)
                viewModel.autoResetShift()
            } else {
                // Punctuation, digits, emoji: ends any word being transliterated.
                finishTranslit()
                set(current + key)
                viewModel.autoResetShift()
            }
        }
    }

    val lastWord = current.split(' ', '\n').lastOrNull() ?: ""
    viewModel.updateSuggestions(lastWord)
}

/** UTF-16 length of the last visible character, so backspace never splits an emoji. */
private fun lastGraphemeLength(text: String): Int {
    val it = BreakIterator.getCharacterInstance().apply { setText(text) }
    val start = it.preceding(text.length)
    return if (start == BreakIterator.DONE) 1 else text.length - start
}
