package su.bvgm.ui.search

import kotlin.math.max

/**
 * Post-corrects speech-recognized text by matching word windows (1..4 words) against
 * canonical Vaishnava/Sanskrit terms. Pure Kotlin, no external deps.
 */
object VaishnavaTextNormalizer {

    fun normalize(text: String, terms: List<String> = SANSKRIT_BIAS_TERMS): String {
        if (text.isBlank() || terms.isEmpty()) return text
        val tokens = tokenize(text)
        if (tokens.isEmpty()) return text
        val dict = terms.map { term ->
            DictEntry(term = term, key = key(term))
        }.sortedByDescending { it.key.length }

        val out = tokens.toMutableList()
        var i = 0
        while (i < out.size) {
            var bestMatch: Match? = null
            val maxN = minOf(4, out.size - i)
            for (n in 1..maxN) {
                val window = out.subList(i, i + n)
                val joined = window.joinToString("") { it.word }
                val k = key(joined)
                if (k.isEmpty()) continue
                for (entry in dict) {
                    if (!lengthOk(k, entry.key)) continue
                    val ratio = ratio(k, entry.key)
                    if (ratio < 0.82) continue
                    val candidate = Match(n, entry.term, ratio)
                    val cur = bestMatch
                    if (cur == null || candidate.ratio > cur.ratio ||
                        (candidate.ratio == cur.ratio && candidate.n < cur.n)
                    ) {
                        bestMatch = candidate
                    }
                }
            }
            val m = bestMatch
            if (m != null) {
                val window = out.subList(i, i + m.n)
                val replacement = applyCaseAndPunctuation(window, m.term)
                out[i] = Token(replacement, "")
                for (j in 1 until m.n) out[i + j] = Token("", "")
                i += m.n
            } else {
                i++
            }
        }
        return out.filter { it.word.isNotEmpty() || it.trailing.isNotEmpty() }
            .joinToString("") { it.word + it.trailing }
    }

    private data class Token(val word: String, val trailing: String)
    private data class DictEntry(val term: String, val key: String)
    private data class Match(val n: Int, val term: String, val ratio: Double)

    private fun tokenize(text: String): List<Token> {
        val result = mutableListOf<Token>()
        var i = 0
        while (i < text.length) {
            while (i < text.length && text[i].isWhitespace()) {
                // attach leading whitespace to previous trailing or drop at start
                if (result.isNotEmpty()) {
                    val last = result.removeAt(result.lastIndex)
                    result.add(last.copy(trailing = last.trailing + text[i]))
                }
                i++
            }
            if (i >= text.length) break
            val start = i
            while (i < text.length && !text[i].isWhitespace()) i++
            val raw = text.substring(start, i)
            val split = splitPunctuation(raw)
            result.add(Token(split.first, split.second))
        }
        return result
    }

    private fun splitPunctuation(raw: String): Pair<String, String> {
        val firstLetter = raw.indexOfFirst { it.isLetterOrDigit() }
        val lastLetter = raw.indexOfLast { it.isLetterOrDigit() }
        if (firstLetter == -1 || lastLetter == -1) return "" to raw
        val leading = raw.substring(0, firstLetter)
        val word = raw.substring(firstLetter, lastLetter + 1)
        val trailing = raw.substring(lastLetter + 1)
        // keep leading punctuation attached to word for simplicity
        return (leading + word) to trailing
    }

    private fun key(s: String): String = buildString(s.length) {
        for (c in s.lowercase()) {
            val n = when (c) {
                'ё', 'е' -> 'и'
                'о' -> 'а'
                '-', ' ', '\u00A0' -> null
                else -> if (c.isLetterOrDigit()) c else null
            }
            if (n != null) append(n)
        }
    }

    private fun lengthOk(a: String, b: String): Boolean = kotlin.math.abs(a.length - b.length) <= 3

    private fun ratio(a: String, b: String): Double {
        if (a == b) return 1.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 0.0
        val dist = levenshtein(a, b)
        return 1.0 - dist.toDouble() / maxLen.toDouble()
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in a.indices) {
            cur[0] = i + 1
            val ca = a[i]
            for (j in b.indices) {
                val cost = if (ca == b[j]) 0 else 1
                cur[j + 1] = minOf(cur[j] + 1, prev[j + 1] + 1, prev[j] + cost)
            }
            System.arraycopy(cur, 0, prev, 0, cur.size)
        }
        return prev[b.length]
    }

    private fun applyCaseAndPunctuation(window: List<Token>, canonical: String): String {
        val trailing = window.lastOrNull()?.trailing.orEmpty()
        val leading = window.firstOrNull()?.word?.takeWhile { !it.isLetterOrDigit() }.orEmpty()
        val firstWord = window.firstOrNull()?.word?.dropWhile { !it.isLetterOrDigit() }.orEmpty()
        val capped = if (firstWord.firstOrNull()?.isUpperCase() == true) capitalizeLike(canonical) else canonical
        return leading + capped + trailing
    }

    private fun capitalizeLike(canonical: String): String {
        if (canonical.isEmpty()) return canonical
        val chars = canonical.toCharArray()
        var first = true
        for (i in chars.indices) {
            if (chars[i].isLetter()) {
                chars[i] = if (first) chars[i].titlecaseChar() else chars[i]
                if (first) first = false
            }
        }
        return String(chars)
    }
}
