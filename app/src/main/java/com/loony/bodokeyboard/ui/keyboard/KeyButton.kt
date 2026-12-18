@file:OptIn(ExperimentalFoundationApi::class)

package com.loony.bodokeyboard.ui.keyboard

import android.view.HapticFeedbackConstants
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.KeyboardDoubleArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import com.loony.bodokeyboard.data.KeyboardMode
import com.loony.bodokeyboard.ui.theme.AccentBlue
import com.loony.bodokeyboard.ui.theme.CapsActive
import com.loony.bodokeyboard.ui.theme.HintTxt
import com.loony.bodokeyboard.ui.theme.KeyNorm
import com.loony.bodokeyboard.ui.theme.KeyPressed
import com.loony.bodokeyboard.ui.theme.KeyShape
import com.loony.bodokeyboard.ui.theme.KeySpec
import com.loony.bodokeyboard.ui.theme.KeySpecP
import com.loony.bodokeyboard.ui.theme.KeyTxt
import com.loony.bodokeyboard.ui.theme.KeyTxtDark
import com.loony.bodokeyboard.ui.theme.PillShape
import com.loony.bodokeyboard.viewmodel.KeyboardViewModel
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun KeyButton(
    key: String,
    mode: KeyboardMode,
    isCapsLock: Boolean,
    viewModel: KeyboardViewModel?,
    modifier: Modifier = Modifier,
    hint: String? = null,
    onSpaceDrag: (Int) -> Unit = {},
    onSwipeLeft: (() -> Unit)? = null,
    onLongPress: ((String) -> Unit)? = null,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val view = LocalView.current
    var dragAccumulator by remember { mutableFloatStateOf(0f) }

    // rememberUpdatedState lets stable lambdas below always call the latest callback
    // without being recreated themselves on every recomposition.
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnSpaceDrag by rememberUpdatedState(onSpaceDrag)
    val currentOnSwipeLeft by rememberUpdatedState(onSwipeLeft)
    // One word per this much leftward drag on backspace.
    val swipeStepPx = with(LocalDensity.current) { 28.dp.toPx() }
    val currentView by rememberUpdatedState(view)

    // Set once backspace auto-repeat has fired during the current press, so
    // the click that combinedClickable still delivers on release is dropped
    // instead of deleting one character too many.
    val repeatFired = remember { mutableStateOf(false) }

    val stableOnClick = remember {
        {
            if (repeatFired.value) {
                repeatFired.value = false
            } else {
                if (viewModel?.hapticEnabled?.value == true)
                    currentView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                currentOnClick()
            }
        }
    }

    // Keyed on nullability: onLongPress is either always provided or never provided per key.
    val stableOnLongClick = remember(onLongPress != null) {
        if (onLongPress == null) null
        else {
            {
                currentView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                currentOnLongPress?.invoke(key)
                Unit
            }
        }
    }

    LaunchedEffect(isPressed) {
        if (isPressed && key == "BACKSPACE") {
            // Reset per press: a hold that ended off-key delivers no click,
            // so a stale flag would otherwise swallow the next real tap.
            repeatFired.value = false
            delay(400)
            repeatFired.value = true
            while (true) {
                currentOnClick()
                delay(60)
            }
        }
    }

    val isSpecial   = key in setOf("SHIFT", "BACKSPACE", "SYM", "ABC", "SYM_PAGE", "EMOJI_SWITCH", ",", ".", "1234")
    val isEnter     = key == "ENTER"
    val isPill      = key == "ENTER"
    val isShiftCaps = key == "SHIFT" && isCapsLock

    val bgColor = when {
        key == "ENTER"         -> if (isPressed) AccentBlue.copy(alpha = 0.8f) else AccentBlue
        isShiftCaps            -> CapsActive
        isSpecial              -> if (isPressed) KeySpecP else KeySpec
        else                   -> if (isPressed) KeyPressed else KeyNorm
    }

    // change: key_height
    val height = 42.dp * (viewModel?.keyboardHeightMultiplier?.floatValue ?: 1f)
    // The popup is 1.8× key height, anchored at the key's top; lifting it by
    // 0.8× makes its bottom edge sit on the key's bottom edge at any density.
    val popupLift = with(LocalDensity.current) { (height * 0.8f).roundToPx() }
    val isSpaceKey = key == "SPACE" || key == " "

    val icon: ImageVector? = when (key) {
        "BACKSPACE"    -> Icons.AutoMirrored.Filled.Backspace
        "ENTER"        -> resolveEnterIcon(viewModel)
        "EMOJI_SWITCH" -> Icons.Default.EmojiEmotions
        "SHIFT"        -> when {
            isCapsLock                -> Icons.Default.KeyboardDoubleArrowUp
            mode == KeyboardMode.BODO -> null
            else                      -> Icons.Default.ArrowUpward
        }
        else -> null
    }

    val label = when (key) {
        "SHIFT"        -> if (mode == KeyboardMode.BODO && !isCapsLock) "आ/क" else ""
        "SPACE"        -> when (mode) {
            KeyboardMode.BODO     -> "बर'"
            KeyboardMode.TRANSLIT -> "बर' (Translit)"
            KeyboardMode.ENGLISH  -> "" // Gboard English space is blank
            KeyboardMode.NUMERIC  -> "Space"
            else                  -> ""
        }
        "SYM"          -> "?123"
        "SYM_PAGE"     -> if (viewModel?.isSymbols2?.value == true) "?123" else "=\\<"
        "1234"         -> "12\n34"
        "ABC"          -> "ABC"
        "BACKSPACE"    -> ""
        "EMOJI_SWITCH" -> ""
        "ENTER"        -> ""
        else           -> key
    }

    val contentColor = when {
        key == "ENTER" -> KeyTxtDark
        else -> KeyTxt
    }

    val fontSize = when {
        key == "SHIFT" && mode == KeyboardMode.BODO         -> 13.sp
        key in setOf("SHIFT", "BACKSPACE", "ENTER")         -> 22.sp
        key in setOf("SYM", "ABC")                          -> 16.sp
        key == "SPACE"                                       -> 13.sp
        key.length > 2                                       -> 12.sp
        else                                                 -> 20.sp
    }

    Box(
        modifier = modifier
            .height(height)
            .clip(if (isPill) PillShape else KeyShape)
            .background(bgColor)
            // The space key's label is often blank; give screen readers a name.
            .then(if (isSpaceKey) Modifier.semantics { contentDescription = "Space" } else Modifier)
            .then(
                if (key == "SPACE") Modifier.pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd    = { dragAccumulator = 0f },
                        onDragCancel = { dragAccumulator = 0f },
                        onHorizontalDrag = { _, amount ->
                            dragAccumulator += amount
                            if (abs(dragAccumulator) > 40f) {
                                currentOnSpaceDrag(if (dragAccumulator > 0) 1 else -1)
                                dragAccumulator = 0f
                                currentView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                        }
                    )
                } else Modifier
            )
            .then(
                // Swipe left on backspace: delete a word per step, Gboard-style.
                if (onSwipeLeft != null) Modifier.pointerInput(Unit) {
                    var swipe = 0f
                    detectHorizontalDragGestures(
                        onDragStart  = { swipe = 0f },
                        onDragEnd    = { swipe = 0f },
                        onDragCancel = { swipe = 0f },
                        onHorizontalDrag = { change, amount ->
                            change.consume()
                            swipe += amount
                            while (swipe < -swipeStepPx) {
                                swipe += swipeStepPx
                                currentOnSwipeLeft?.invoke()
                                currentView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            if (swipe > 0f) swipe = 0f   // dragging back right doesn't bank credit
                        }
                    )
                } else Modifier
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication        = null,
                onClick           = stableOnClick,
                onLongClick       = stableOnLongClick,
            )
    ) {
        val popupEnabled = viewModel?.popupPreviewEnabled?.value ?: true
        if (isPressed && popupEnabled && !isSpecial && !isEnter && !isSpaceKey) {
            Popup(
                alignment = Alignment.TopCenter,
                offset = IntOffset(0, -popupLift)
            ) {
                Box(
                    modifier = Modifier
                        .size(height * 1.3f, height * 1.8f)
                        .shadow(8.dp, RoundedCornerShape(12.dp))
                        .background(KeyNorm, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = Color.White,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (icon != null) {
            Icon(
                imageVector        = icon,
                contentDescription = when (key) {
                    "BACKSPACE" -> "Backspace"
                    "ENTER"     -> "Enter"
                    "SHIFT"     -> "Shift"
                    "EMOJI_SWITCH" -> "Emoji"
                    else        -> null
                },
                tint               = contentColor,
                modifier           = Modifier.align(Alignment.Center).size(24.dp)
            )
        } else {
            Text(
                text       = label,
                modifier   = Modifier.align(Alignment.Center),
                fontSize   = fontSize,
                fontWeight = if (isPill) FontWeight.Medium else FontWeight.Normal,
                color      = contentColor
            )
        }

        if (hint != null) {
            Text(
                text       = hint,
                modifier   = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 6.dp),
                fontSize   = 10.sp,
                color      = HintTxt,
                fontWeight = FontWeight.Normal,
            )
        }
    }
}

private fun resolveEnterIcon(viewModel: KeyboardViewModel?): ImageVector {
    val inputType   = viewModel?.editorInfo?.inputType ?: 0
    val isMultiLine = (inputType and EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE) != 0
    if (isMultiLine) return Icons.AutoMirrored.Filled.KeyboardReturn
    return when (viewModel?.imeAction?.value) {
        EditorInfo.IME_ACTION_SEARCH -> Icons.Default.Search
        EditorInfo.IME_ACTION_SEND   -> Icons.AutoMirrored.Filled.Send
        EditorInfo.IME_ACTION_GO     -> Icons.AutoMirrored.Filled.ArrowForward
        EditorInfo.IME_ACTION_DONE   -> Icons.Default.Done
        else                         -> Icons.AutoMirrored.Filled.KeyboardReturn
    }
}
