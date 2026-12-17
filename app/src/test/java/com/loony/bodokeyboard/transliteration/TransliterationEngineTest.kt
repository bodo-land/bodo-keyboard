package com.loony.bodokeyboard.transliteration

import org.junit.Assert.assertEquals
import org.junit.Test

class TransliterationEngineTest {

    private val engine = TransliterationEngine()
    private fun t(latin: String) = engine.transliterate(latin)

    // ── Tokenizer ─────────────────────────────────────────────────────────────

    @Test fun tokenizerPrefersLongestMatch() {
        val tokens = engine.tokenize("khywi")
        assertEquals(listOf("khy", "wi"), tokens.map { it.raw })
        assertEquals(
            listOf(TransliterationEngine.TokenKind.CONSONANT, TransliterationEngine.TokenKind.VOWEL),
            tokens.map { it.kind }
        )
    }

    @Test fun unknownCharactersPassThrough() {
        val tokens = engine.tokenize("b1")
        assertEquals(TransliterationEngine.TokenKind.PASSTHROUGH, tokens[1].kind)
        assertEquals("ब1", t("b1"))
    }

    // ── Vowels ────────────────────────────────────────────────────────────────

    @Test fun standaloneVowelsAtWordStart() {
        assertEquals("आ", t("a"))
        assertEquals("इ", t("i"))
        assertEquals("उ", t("u"))
        assertEquals("ए", t("e"))
        assertEquals("ओ", t("w"))
        assertEquals("अ", t("o"))
    }

    @Test fun vowelAfterConsonantBecomesMatra() {
        assertEquals("खा", t("ka"))
        assertEquals("नि", t("ni"))
        assertEquals("नो", t("nw"))
        assertEquals("बै", t("bwi"))
    }

    @Test fun inherentOAddsNoSign() {
        assertEquals("बद", t("bodo"))
    }

    @Test fun vowelAfterVowelIsStandalone() {
        assertEquals("आए", t("ae"))
        assertEquals("ऐ", t("ai")) // "ai" is a single vowel token
    }

    // ── Consonant clusters ────────────────────────────────────────────────────

    @Test fun consecutiveConsonantsGetHalant() {
        assertEquals("ख्स", t("ks"))
        assertEquals("ब्ला", t("bla"))
    }

    // ── ng / M rule ───────────────────────────────────────────────────────────

    @Test fun ngBecomesAnusvara() {
        assertEquals("नों", t("nwng"))
        assertEquals("थां", t("thang"))
    }

    @Test fun ngBeforeVowelAddsGa() {
        assertEquals("थांगा", t("thanga"))
    }

    // ── Unaspirated ko / to / po ──────────────────────────────────────────────

    @Test fun plainKTPAreAspirated() {
        assertEquals("ख", t("k"))
        assertEquals("थ", t("t"))
        assertEquals("फ", t("p"))
    }

    @Test fun koToPoAreUnaspirated() {
        assertEquals("क", t("ko"))
        assertEquals("त", t("to"))
        assertEquals("प", t("po"))
    }

    @Test fun ouIsNotSwallowedByKo() {
        assertEquals("खौ", t("kou"))
    }

    // ── Case-sensitive keys ───────────────────────────────────────────────────

    @Test fun capitalsAreDifferentLetters() {
        // This is why auto-capitalize must stay off in transliteration mode.
        assertEquals("य", t("I"))
        assertEquals("व", t("O"))
        assertEquals("इ", t("i"))
    }

    // ── Specials ──────────────────────────────────────────────────────────────

    @Test fun specialsMapToSymbols() {
        assertEquals("।", t("|"))
        assertEquals("॥", t("||"))
    }

    @Test fun apostropheIsAscii() {
        // Must match the Bodo layout key and bodo_words.txt.
        assertEquals("बार'", t("bar'"))
    }

    @Test fun underscoreBreaksAVowelSequence() {
        assertEquals("आइ", t("a_i"))
    }

    // ── Learned rules and streaming ───────────────────────────────────────────

    @Test fun learnedRulesOverrideWholeWords() {
        val e = TransliterationEngine()
        e.updateRules(mapOf("bodo" to "बर'"))
        assertEquals("बर'", e.transliterate("bodo"))
        // Overrides are whole-word only; a prefix still uses the default rules.
        assertEquals("बद", e.transliterate("bod"))
    }

    @Test fun feedShowsWholeBufferAsPending() {
        val r = engine.feed("ba", 'r')
        assertEquals("", r.commit)
        assertEquals("बार", r.pending)
    }

    @Test fun backspaceRemovesOneKeystroke() {
        assertEquals("ba", engine.backspace("bar"))
        assertEquals("", engine.backspace(""))
    }

    @Test fun emptyInput() {
        assertEquals("", t(""))
    }

    // ── Apostrophe normalisation ──────────────────────────────────────────────

    @Test fun apostropheLookalikesAreFolded() {
        assertEquals("बर'", BodoTranslitMappings.normalizeApostrophes("बरʼ"))
        assertEquals("बर'", BodoTranslitMappings.normalizeApostrophes("बर’"))
        assertEquals("बर'", BodoTranslitMappings.normalizeApostrophes("बर'"))
    }
}
