package com.pushengagereactnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationDataParserTest {

    private fun nested(depth: Int): String =
        "{\"a\":" + "[".repeat(depth) + "]".repeat(depth) + "}"

    @Test
    fun parse_jsonObject_returnsItsEntries() {
        assertEquals(mapOf("route" to "cart", "id" to "42"), NotificationDataParser.parse("{\"route\":\"cart\",\"id\":\"42\"}"))
    }

    @Test
    fun parse_scalarValues_keepTheirJsonTypes() {
        // As in 1.1.0: a host app's own deep links may carry numbers and booleans.
        assertEquals(mapOf("n" to 42, "b" to true, "s" to "x"), NotificationDataParser.parse("{\"n\":42,\"b\":true,\"s\":\"x\"}"))
    }

    @Test
    fun parse_jsonNullLiteral_returnsEmpty() {
        // The native SDK sends Gson().toJson(null) == "null" when a push has no data.
        assertTrue(NotificationDataParser.parse("null").isEmpty())
    }

    @Test
    fun parse_nonJson_returnsEmpty() {
        assertTrue(NotificationDataParser.parse("not json").isEmpty())
    }

    @Test
    fun parse_overCap_returnsEmptyWithoutParsing() {
        // The audit's crash payload: 80,000 levels, about 160 KB.
        assertTrue(NotificationDataParser.parse(nested(80_000)).isEmpty())
    }

    @Test
    fun parse_deepNestingUnderCap_doesNotThrow() {
        val raw = nested(NotificationDataParser.MAX_CHARS / 2 - 8)
        assertTrue(raw.length <= NotificationDataParser.MAX_CHARS)
        NotificationDataParser.parse(raw)
    }

    // What this does NOT cover: JVM tests use the desktop org.json artifact,
    // which rejects nesting deeper than 512 with a JSONException, so the
    // `catch (StackOverflowError)` branch in parse() is never reached here.
    // Android's built-in org.json has no depth limit; there that catch is
    // defence in depth, since the 16 KB cap keeps nesting near 8,000 levels,
    // far below what overflows the main thread (about 80,000 on API 34).
    @Test
    fun parse_deepNesting_returnsEmpty() {
        var thrown: Throwable? = null
        var result: Map<String, Any>? = null
        val t = Thread(null, {
            try {
                result = NotificationDataParser.parse(nested(NotificationDataParser.MAX_CHARS / 2 - 8))
            } catch (e: Throwable) {
                thrown = e
            }
        }, "small-stack", 64 * 1024)
        t.start()
        t.join()
        assertEquals(null, thrown)
        assertTrue(result!!.isEmpty())
    }
}
