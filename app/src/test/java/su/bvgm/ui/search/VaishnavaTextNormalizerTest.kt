package su.bvgm.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class VaishnavaTextNormalizerTest {

    private val terms = listOf(
        "Бхагавад гита",
        "Шримад Бхагаватам",
        "Чайтанья Махапрабху",
        "Гаура-пурнима",
        "Мадхвачарья",
        "Джанмаштами",
        "Харе Кришна",
    )

    @Test
    fun `joins split sanskrit words`() {
        val input = "Сегодня читали баба гитара и радовались"
        // "баба гитара" is too far; but "бхагавад гита" split form should work
        val input2 = "Сегодня читали бхагавад гита и радовались"
        assertEquals(
            "Сегодня читали Бхагавад гита и радовались",
            VaishnavaTextNormalizer.normalize(input2, terms)
        )
    }

    @Test
    fun `fixes split multiword name with vowel typos`() {
        val input = "мы повторяли чайтанья маха прабху утром"
        assertEquals(
            "мы повторяли Чайтанья Махапрабху утром",
            VaishnavaTextNormalizer.normalize(input, terms)
        )
    }

    @Test
    fun `handles punctuation and sentence start case`() {
        val input = "Мадхва чарья, великий ачарья. джан маштами!"
        val out = VaishnavaTextNormalizer.normalize(input, terms)
        assertEquals("Мадхвачарья, великий ачарья. Джанмаштами!", out)
    }

    @Test
    fun `keeps normal russian words`() {
        val input = "Мама мыла раму и пошла домой."
        assertEquals(input, VaishnavaTextNormalizer.normalize(input, terms))
    }

    @Test
    fun `normalizes hyphenated term`() {
        val input = "Завтра гаура пурнима праздник"
        assertEquals(
            "Завтра Гаура-пурнима праздник",
            VaishnavaTextNormalizer.normalize(input, terms)
        )
    }
}
