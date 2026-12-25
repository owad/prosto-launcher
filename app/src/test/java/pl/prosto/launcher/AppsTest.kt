package pl.prosto.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppsTest {
    @Test
    fun normalizeStripsPolishLetters() {
        assertEquals("zolta lodz", Apps.normalize("Żółta Łódź"))
    }

    @Test
    fun keyRoundTrip() {
        val key = Apps.keyOf("com.example", "com.example.Main\$Inner", 10)
        assertEquals(Triple("com.example", "com.example.Main\$Inner", 10L), Apps.parseKey(key))
    }

    @Test
    fun parseKeyRejectsGarbage() {
        assertNull(Apps.parseKey("bez-ukosnika#1"))
        assertNull(Apps.parseKey("a/b#x"))
    }

    @Test
    fun usageFormat() {
        assertEquals("5 min", Usage.format(5 * 60_000L))
        assertEquals("2 h 3 min", Usage.format((2 * 60 + 3) * 60_000L))
    }
}
