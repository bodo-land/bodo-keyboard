package com.loony.bodokeyboard.ui.emoji

import android.graphics.Paint
import java.util.concurrent.ConcurrentHashMap

/**
 * What this phone's emoji font can actually draw.
 *
 * The emoji lists include emoji up to Unicode 15, but the app runs on Android 7
 * and up, whose fonts stop much earlier; unsupported emoji show as empty boxes.
 * [Paint.hasGlyph] answers whether a whole sequence renders as a single glyph,
 * so it also tells us which emoji accept skin tones on this device.
 */
internal object EmojiSupport {

    private val paint = Paint()
    private val cache = ConcurrentHashMap<String, Boolean>()

    /** True if the font draws [emoji] as one glyph (not a box or a pair of pieces). */
    fun canShow(emoji: String): Boolean = cache.getOrPut(emoji) {
        // Paint isn't thread-safe; warmUp() runs on a background thread.
        synchronized(paint) { paint.hasGlyph(emoji) }
    }

    /** [EMOJI_CATEGORIES] without the emoji this phone can't draw. */
    val categories: List<Pair<String, List<String>>> by lazy {
        EMOJI_CATEGORIES.map { (name, emojis) -> name to emojis.filter(::canShow) }
    }

    /** [EMOJI_KEYWORDS] without the emoji this phone can't draw. */
    val keywords: Map<String, List<String>> by lazy {
        EMOJI_KEYWORDS.mapValues { (_, emojis) -> emojis.filter(::canShow) }
    }

    /** Check every emoji once, off the main thread, before the panel first opens. */
    fun warmUp() {
        Thread({ categories; keywords }, "emoji-support").apply { isDaemon = true }.start()
    }

    private val SKIN_TONES = listOf(0x1F3FB, 0x1F3FC, 0x1F3FD, 0x1F3FE, 0x1F3FF)
    private const val VS16 = 0xFE0F

    /**
     * [emoji] followed by its five skin-tone variants, or an empty list when the
     * emoji doesn't take skin tones (🍕) or this phone can't draw them.
     *
     * The tone goes straight after the first code point, replacing a VS16
     * (U+FE0F) there if present: ✌️ → ✌🏽, 🧑‍💻 → 🧑🏽‍💻, 🏃‍♀️ → 🏃🏽‍♀️.
     */
    fun skinToneVariants(emoji: String): List<String> {
        val cps = emoji.codePoints().toArray()
        if (cps.isEmpty() || cps.any { it in SKIN_TONES }) return emptyList()
        val rest = cps.drop(1).let { if (it.firstOrNull() == VS16) it.drop(1) else it }
        val variants = SKIN_TONES.map { tone ->
            buildString {
                appendCodePoint(cps[0])
                appendCodePoint(tone)
                rest.forEach { appendCodePoint(it) }
            }
        }
        return if (variants.all(::canShow)) listOf(emoji) + variants else emptyList()
    }
}
