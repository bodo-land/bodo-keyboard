package com.loony.bodokeyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class TextEditingTest {

    private fun afterWordDelete(text: String) = text.dropLast(wordDeleteLength(text))

    @Test fun deletesLastWord() = assertEquals("hello ", afterWordDelete("hello world"))
    @Test fun deletesTrailingSpacesWithTheWord() = assertEquals("hello ", afterWordDelete("hello world   "))
    @Test fun stopsAtNewline() = assertEquals("line one\n", afterWordDelete("line one\nsecond"))
    @Test fun trailingNewlineGoesAlone() = assertEquals("line one", afterWordDelete("line one\n"))
    @Test fun singleWord() = assertEquals("", afterWordDelete("hello"))
    @Test fun bodoWord() = assertEquals("आं ", afterWordDelete("आं बर'"))
    @Test fun emojiWordStaysWhole() = assertEquals("hi ", afterWordDelete("hi 👍🏽"))
    @Test fun emptyText() = assertEquals(0, wordDeleteLength(""))
    @Test fun onlySpaces() = assertEquals("", afterWordDelete("   "))
}
