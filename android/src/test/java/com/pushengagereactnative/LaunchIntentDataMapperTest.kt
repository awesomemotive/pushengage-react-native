package com.pushengagereactnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchIntentDataMapperTest {

    @Test
    fun toStringMap_stringMap_returnsItsEntries() {
        // What the native SDK puts on the launch intent: HashMap<String, String>.
        assertEquals(
            mapOf("route" to "cart", "id" to "42"),
            LaunchIntentDataMapper.toStringMap(hashMapOf("route" to "cart", "id" to "42"))
        )
    }

    @Test
    fun toStringMap_nonStringKeysOrValues_areDropped() {
        // Another app can send any Serializable map; only String entries pass.
        val raw = hashMapOf<Any?, Any?>("s" to "x", "n" to 5, 7 to "y", "nested" to hashMapOf("a" to "b"), "nul" to null)
        assertEquals(mapOf("s" to "x"), LaunchIntentDataMapper.toStringMap(raw))
    }

    @Test
    fun toStringMap_nullOrNonMap_returnsEmpty() {
        assertTrue(LaunchIntentDataMapper.toStringMap(null).isEmpty())
        assertTrue(LaunchIntentDataMapper.toStringMap("not a map").isEmpty())
        assertTrue(LaunchIntentDataMapper.toStringMap(listOf("a", "b")).isEmpty())
    }
}
