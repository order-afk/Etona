package com.orderafk.sadetv.ui.tv

/** A key of the search keypad. */
internal sealed interface SearchKey {
    data class Symbol(val char: Char) : SearchKey
    data object Space : SearchKey
    data object Backspace : SearchKey
    data object Clear : SearchKey
}

/** More than any channel needs, and still fits into the line above the keypad. */
internal const val MAX_QUERY_LENGTH = 20

private const val KEYPAD_COLUMNS = 6

/**
 * Six rows of six letters and digits, then three keys of double width. There
 * are no Turkish letters, because the search does not tell "s" from "ş".
 */
internal val KEYPAD_ROWS: List<List<SearchKey>> =
    (('A'..'Z') + ('0'..'9')).map(SearchKey::Symbol).chunked(KEYPAD_COLUMNS) +
        listOf(listOf(SearchKey.Space, SearchKey.Backspace, SearchKey.Clear))

/** The query after [key] was pressed. */
internal fun String.after(key: SearchKey): String = when (key) {
    is SearchKey.Symbol -> (this + key.char).take(MAX_QUERY_LENGTH)
    // Leading and double spaces cannot be seen, so they would only puzzle the user.
    SearchKey.Space -> if (isEmpty() || endsWith(' ')) this else "$this ".take(MAX_QUERY_LENGTH)
    SearchKey.Backspace -> dropLast(1)
    SearchKey.Clear -> ""
}
