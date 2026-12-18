package com.loony.bodokeyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.loony.bodokeyboard.data.KeyboardMode
import com.loony.bodokeyboard.ui.emoji.EmojiKeyboard
import com.loony.bodokeyboard.ui.emoji.GifKeyboard
import com.loony.bodokeyboard.ui.keyboard.KeyButton
import com.loony.bodokeyboard.ui.keyboard.SuggestionBar
import com.loony.bodokeyboard.ui.keyboard.ToolbarRow
import com.loony.bodokeyboard.ui.theme.KbBg
import com.loony.bodokeyboard.viewmodel.KeyboardViewModel

data class KeyboardState(
    val mode: KeyboardMode,
    val isShifted: Boolean,
    val isCapsLock: Boolean,
    val isSymbols: Boolean,
    val isSymbols2: Boolean,
    val isEmailField: Boolean
) {
    val isQwerty: Boolean
        get() = mode == KeyboardMode.ENGLISH || mode == KeyboardMode.TRANSLIT
}

data class KeyRowModel(
    val keys: List<String>,
    val horizontalSpacing: Dp = 5.dp,
    val verticalPadding: Dp = 0.dp,
    val horizontalPadding: Dp = 0.dp,
    val isRow2: Boolean = false 
)

interface KeyboardLayout {
    fun rows(): List<KeyRowModel>
}

internal class EnglishLayout(
    private val isShifted: Boolean,
    private val isEmailField: Boolean
) : KeyboardLayout {

    private val bottomRow = if (isEmailField)
        listOf("SYM", ",", "EMOJI_SWITCH", "SPACE", "@", "ENTER")
    else
        listOf("SYM", ",", "EMOJI_SWITCH", "SPACE", ".", "ENTER")

    override fun rows() = if (!isShifted) listOf(
        KeyRowModel(keys = listOf("q","w","e","r","t","y","u","i","o","p")),
        KeyRowModel(keys = listOf("a","s","d","f","g","h","j","k","l"), isRow2 = true),
        KeyRowModel(keys = listOf("SHIFT","z","x","c","v","b","n","m","BACKSPACE")),
        KeyRowModel(keys = bottomRow)
    ) else listOf(
        KeyRowModel(keys = listOf("Q","W","E","R","T","Y","U","I","O","P")),
        KeyRowModel(keys = listOf("A","S","D","F","G","H","J","K","L"), isRow2 = true),
        KeyRowModel(keys = listOf("SHIFT","Z","X","C","V","B","N","M","BACKSPACE")),
        KeyRowModel(keys = bottomRow)
    )
}

private class SymbolsLayout : KeyboardLayout {
    override fun rows() = listOf(
        KeyRowModel(keys = listOf("1","2","3","4","5","6","7","8","9","0")),
        KeyRowModel(keys = listOf("@","#","₹","_","&","-","+","(",")","/")),
        KeyRowModel(keys = listOf("SYM_PAGE","*","\"","'",":",";","!","?","BACKSPACE")),
        KeyRowModel(keys = listOf("ABC",",","1234","SPACE",".","ENTER"))
    )
}

private class Symbols2Layout : KeyboardLayout {
    override fun rows() = listOf(
        KeyRowModel(keys = listOf("~","`","|","•","√","π","÷","×","§","Δ")),
        KeyRowModel(keys = listOf("€","¥","$","¢","^","°","=","{","}","\\")),
        KeyRowModel(keys = listOf("SYM_PAGE","%","©","®","™","✓","[","]","BACKSPACE")),
        KeyRowModel(keys = listOf("ABC","<","1234","SPACE",">","ENTER"))
    )
}

private class BodoLayout(
    private val isShifted: Boolean,
    private val isEmailField: Boolean
) : KeyboardLayout {

    // "'" is part of Bodo spelling (बर', बड') — ASCII, to match bodo_words.txt.
    private val bottomRow = if (isEmailField)
        listOf("SYM", ",", "EMOJI_SWITCH", "SPACE", "@", "ENTER")
    else
        listOf("SYM", ",", "EMOJI_SWITCH", "SPACE", "'", "।", "ENTER")

    // Rows are padded with half-key spacers (isRow2) so every row spans
    // 10 key-widths and columns line up: SHIFT/BACKSPACE weigh 1.5 each.
    override fun rows() = if (isShifted) listOf(
        KeyRowModel(keys = listOf("अ","आ","इ","ई","उ","ऊ","ऋ","ए","ऐ","ओ","औ")),
        KeyRowModel(keys = listOf("ा","ि","ी","ु","ू","ृ","े","ै","ो","ौ")),
        KeyRowModel(keys = listOf("ं","ः","ँ","्","।","॥","०","१","२","३")),
        KeyRowModel(keys = listOf("SHIFT","४","५","६","७","८","९","BACKSPACE"), isRow2 = true),
        KeyRowModel(keys = bottomRow)
    ) else listOf(
        KeyRowModel(keys = listOf("क","ख","ग","घ","ङ","च","छ","ज","झ","ञ")),
        KeyRowModel(keys = listOf("ट","ठ","ड","ढ","ण","त","थ","द","ध","न")),
        KeyRowModel(keys = listOf("प","फ","ब","भ","म","य","र","ल","व"), isRow2 = true),
        KeyRowModel(keys = listOf("SHIFT","श","ष","स","ह","ड़","ढ़","क्ष","BACKSPACE")),
        KeyRowModel(keys = bottomRow)
    )
}

/**
 * Number / phone pad: a 5-column grid (every key weighs 1). The left column
 * carries the phone symbols, the right one the sign key, space and
 * backspace; "," and "." sit either side of 0 for decimal input.
 */
private class NumericLayout : KeyboardLayout {
    override fun rows() = listOf(
        KeyRowModel(keys = listOf("+", "1", "2", "3", "-")),
        KeyRowModel(keys = listOf("*", "4", "5", "6", "SPACE")),
        KeyRowModel(keys = listOf("#", "7", "8", "9", "BACKSPACE")),
        KeyRowModel(keys = listOf("ABC", ",", "0", ".", "ENTER"))
    )
}

/** Accented Latin alternates offered on long-press, keyed by lowercase base letter. */
private val ALTERNATE_CHARS: Map<String, List<String>> = mapOf(
    "a" to listOf("à", "á", "â", "ã", "ä", "å", "ā"),
    "e" to listOf("è", "é", "ê", "ë", "ē"),
    "i" to listOf("ì", "í", "î", "ï", "ī"),
    "o" to listOf("ò", "ó", "ô", "õ", "ö", "ø", "ō"),
    "u" to listOf("ù", "ú", "û", "ü", "ū"),
    "n" to listOf("ñ"),
    "c" to listOf("ç", "ć"),
    "s" to listOf("ś", "š"),
    "y" to listOf("ý", "ÿ"),
    "z" to listOf("ź", "ž", "ż"),
    "g" to listOf("ğ"),
    "l" to listOf("ł")
)

private fun alternatesFor(key: String): List<String> {
    if (key.length != 1) return emptyList()
    val lower = key.lowercase()
    val alts = ALTERNATE_CHARS[lower] ?: return emptyList()
    return if (key == lower) alts else alts.map { it.uppercase() }
}

/**
 * What a long-press on [key] offers: its number hint first (when hints are
 * shown, so the "1"…"0" printed on q…p is actually typeable), then accents.
 */
private fun longPressOptions(key: String, withDigit: Boolean): List<String> =
    listOfNotNull(if (withDigit) getHint(key) else null) + alternatesFor(key)

private fun resolveLayout(state: KeyboardState): KeyboardLayout = when {
    state.mode == KeyboardMode.NUMERIC -> NumericLayout()
    state.isSymbols2 -> Symbols2Layout()
    state.isSymbols  -> SymbolsLayout()
    state.isQwerty   -> EnglishLayout(state.isShifted, state.isEmailField)
    else             -> BodoLayout(state.isShifted, state.isEmailField)
}

@Composable
fun KeyboardScreen(
    viewModel: KeyboardViewModel,
    onKeyClick: (String) -> Unit,
    onSuggestionClick: (String) -> Unit,
    onSpaceDrag: (Int) -> Unit = {}
) {
    val state by remember {
        derivedStateOf {
            KeyboardState(
                mode         = viewModel.keyboardMode.value,
                isShifted    = viewModel.isShifted.value,
                isCapsLock   = viewModel.isCapsLock.value,
                isSymbols    = viewModel.isSymbols.value,
                isSymbols2   = viewModel.isSymbols2.value,
                isEmailField = viewModel.isEmailField.value
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(KbBg)
            .navigationBarsPadding() // Robust padding for navigation bars
    ) {
        when (state.mode) {
            KeyboardMode.EMOJI -> EmojiKeyboard(viewModel, onKeyClick)
            KeyboardMode.GIF   -> GifKeyboard(viewModel, onKeyClick)
            else -> KeyboardContent(state, viewModel, onKeyClick, onSuggestionClick, onSpaceDrag)
        }
    }
}

@Composable
private fun KeyboardContent(
    state: KeyboardState,
    viewModel: KeyboardViewModel,
    onKeyClick: (String) -> Unit,
    onSuggestionClick: (String) -> Unit,
    onSpaceDrag: (Int) -> Unit
) {
    val layout = remember(state) { resolveLayout(state) }
    var longPressedKey by remember { mutableStateOf<String?>(null) }
    // Long-pressing the top row always offers its digit; the setting only
    // controls whether the small digit labels are drawn on the keys.
    val showHints = state.isQwerty && !state.isSymbols

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
    ) {
        if (viewModel.suggestionsEnabled.value || longPressedKey != null) {
            SuggestionBar(
                suggestions = viewModel.suggestions.value,
                longPressKey = longPressedKey,
                longPressAlts = longPressedKey?.let { longPressOptions(it, showHints) } ?: emptyList(),
                onSuggestion = onSuggestionClick,
                onAlternate = { alt -> onKeyClick(alt); longPressedKey = null },
                onDismissAlts = { longPressedKey = null }
            )
        }

        ToolbarRow(
            mode = state.mode,
            isSuggestionsEnabled = viewModel.suggestionsEnabled.value,
            onKeyClick = onKeyClick
        )

        // The settings icon sits at the toolbar's far right, directly above
        // "o"/"p" — a bare 4dp here left only ~8dp between the icon's touch
        // target and the key row above it, easy to fat-finger.
        Spacer(Modifier.height(12.dp))

        KeyboardRows(
            rows        = layout.rows(),
            mode        = state.mode,
            isCapsLock  = state.isCapsLock,
            viewModel   = viewModel,
            onKeyClick  = onKeyClick,
            modifier    = Modifier.padding(horizontal = 4.dp),
            onSpaceDrag = onSpaceDrag,
            // Only keys with long-press options (number hint or accents) get
            // a long-press handler — SPACE needs its drag gesture free of
            // competing long-click detection, and BACKSPACE auto-repeats.
            onLongPressKey = { longPressedKey = it },
            showHints      = showHints,
            showHintLabels = viewModel.showHintsEnabled.value
        )
    }
}

/**
 * Renders the key rows of a [KeyboardLayout]. Shared by the main keyboard and
 * by any other surface that needs a real qwerty layout — e.g. the emoji
 * search field reuses this with [EnglishLayout] instead of hand-rolling its
 * own row of keys.
 */
@Composable
fun KeyboardRows(
    rows: List<KeyRowModel>,
    mode: KeyboardMode,
    isCapsLock: Boolean,
    viewModel: KeyboardViewModel,
    onKeyClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onSpaceDrag: (Int) -> Unit = {},
    onLongPressKey: ((String) -> Unit)? = null,
    showHints: Boolean = false,
    showHintLabels: Boolean = true
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                // No inter-element gap here — rows have different numbers of
                // elements (spacers, SHIFT/BACKSPACE, etc.), so a per-gap dp
                // value eats a different total width per row and throws off
                // cross-row column alignment even when weights match exactly.
                // The visual gap is applied per-key below instead, which
                // costs the same fixed width regardless of element count.
                horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                if (row.isRow2) Spacer(Modifier.weight(0.5f))

                val isHintRow = showHints && rows.first() == row
                row.keys.forEach { key ->
                    val hasAlternates = onLongPressKey != null &&
                        longPressOptions(key, isHintRow).isNotEmpty()
                    KeyButton(
                        key = key,
                        hint = if (isHintRow && showHintLabels) getHint(key) else null,
                        modifier = Modifier
                            .weight(keyWeight(key, mode))
                            .padding(horizontal = row.horizontalSpacing / 2),
                        mode = mode,
                        isCapsLock = isCapsLock,
                        viewModel = viewModel,
                        onSpaceDrag = onSpaceDrag,
                        onSwipeLeft = if (key == "BACKSPACE") ({ onKeyClick("BACKSPACE_WORD") }) else null,
                        onLongPress = if (hasAlternates) onLongPressKey else null,
                        onClick = { onKeyClick(key) }
                    )
                }

                if (row.isRow2) Spacer(Modifier.weight(0.5f))
            }
        }
    }
}

private fun getHint(key: String): String? = when(key.lowercase()) {
    "q" -> "1" ; "w" -> "2" ; "e" -> "3" ; "r" -> "4" ; "t" -> "5"
    "y" -> "6" ; "u" -> "7" ; "i" -> "8" ; "o" -> "9" ; "p" -> "0"
    else -> null
}

private fun keyWeight(key: String, mode: KeyboardMode): Float {
    if (mode == KeyboardMode.NUMERIC) return 1f
    return when (key) {
        "SPACE" -> 4f
        "ENTER" -> 1.5f
        "SHIFT", "BACKSPACE", "SYM", "ABC" -> 1.5f
        "EMOJI_SWITCH" -> 1.0f
        "SYM_PAGE", "1234", "<", ">" -> 1.2f
        else -> 1f
    }
}
