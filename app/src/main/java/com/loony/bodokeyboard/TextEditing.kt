package com.loony.bodokeyboard

/**
 * How many UTF-16 units a word-delete removes from the end of [before]:
 * a trailing newline on its own; otherwise trailing spaces plus the word
 * before them, stopping at any whitespace (spaces, tabs or newlines).
 */
internal fun wordDeleteLength(before: CharSequence): Int {
    if (before.isEmpty()) return 0
    if (before.last() == '\n') return 1
    var i = before.length
    while (i > 0 && before[i - 1].isWhitespace() && before[i - 1] != '\n') i--
    while (i > 0 && !before[i - 1].isWhitespace()) i--
    return (before.length - i).coerceAtLeast(1)
}
