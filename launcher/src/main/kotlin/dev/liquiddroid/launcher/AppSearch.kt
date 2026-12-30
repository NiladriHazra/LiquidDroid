package dev.liquiddroid.launcher

import java.text.Normalizer

/** The catalog worker prepares this once per app. Fold marks on Latin
 * letters only. A vowel sign in e.g. a Hindi name can change the word. */
internal fun searchLetters(text: String): String = Normalizer.normalize(buildString {
    var latin = false
    for (c in Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)) {
        when {
            c.category == CharCategory.NON_SPACING_MARK -> if (!latin) append(c)
            c.isWhitespace() || c in "-._’'‐‑–—" -> latin = false
            else -> {
                append(c)
                latin = c.isLetter() && Character.UnicodeScript.of(c.code) == Character.UnicodeScript.LATIN
            }
        }
    }
}, Normalizer.Form.NFC)

/** Match the original spelling first. Keep package names literal so a
 * punctuation-only request never expands to every shortcut. */
internal class AppSearch(query: String) {
    val term = query.trim()
    private val letters = if (term.isEmpty()) "" else searchLetters(term)

    fun rank(name: String, index: String, pkg: String): Int = when {
        term.isEmpty() || name.equals(term, true) || pkg.equals(term, true) -> 0
        letters.isNotEmpty() && letters == index -> 1
        name.startsWith(term, true) || (letters.isNotEmpty() && index.startsWith(letters)) -> 2
        name.contains(term, true) || (letters.isNotEmpty() && index.contains(letters)) -> 3
        pkg.contains(term, true) -> 4
        else -> -1
    }
}
