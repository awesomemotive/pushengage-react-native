package com.pushengagereactnative

import com.pushengage.pushengage.iam.PEIAMInsets
import com.pushengage.pushengage.model.PEActionButton
import com.pushengage.pushengage.logging.PELogLevel
import com.pushengage.pushengage.model.PENotification
import com.pushengage.pushengage.model.PENotificationAction
import com.pushengage.pushengage.model.PENotificationActionType
import com.pushengage.pushengage.model.PENotificationOpenResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAndLoggingMappersTest {

    private fun result(
        actionType: PENotificationActionType = PENotificationActionType.OPENED,
        actionId: String? = null,
        url: String? = null,
        urlOpenedBySdk: Boolean = false,
        tag: String? = null,
        title: String? = null,
        body: String? = null,
        additionalData: Map<String, String> = emptyMap()
    ) = PENotificationOpenResult(
        PENotification(tag, title, body, null, additionalData, listOf(PEActionButton("b1", "Go", null))),
        PENotificationAction(actionType, actionId, url, urlOpenedBySdk)
    )

    // MARK: - NotificationOpenedMapper

    @Test
    fun notificationOpened_buttonTap_carriesEveryField() {
        val fields = NotificationOpenedMapper.fields(
            result(
                actionType = PENotificationActionType.TAKEN,
                actionId = "b1",
                url = "https://example.com/b",
                urlOpenedBySdk = true,
                tag = "n-1",
                title = "Title",
                body = "Body",
                additionalData = mapOf("k" to "v")
            )
        )

        assertEquals(
            mapOf(
                "actionType" to "taken",
                "urlOpenedBySdk" to true,
                "additionalData" to mapOf("k" to "v"),
                "actionId" to "b1",
                "url" to "https://example.com/b",
                "notificationId" to "n-1",
                "title" to "Title",
                "body" to "Body"
            ),
            fields
        )
    }

    @Test
    fun notificationOpened_bareBodyTap_leavesOutAbsentFields() {
        val fields = NotificationOpenedMapper.fields(result())

        assertEquals(
            mapOf(
                "actionType" to "opened",
                "urlOpenedBySdk" to false,
                "additionalData" to emptyMap<String, String>()
            ),
            fields
        )
    }

    @Test
    fun notificationOpened_emptyTag_isLeftOut() {
        val fields = NotificationOpenedMapper.fields(result(tag = ""))
        assertFalse(fields.containsKey("notificationId"))
    }

    @Test
    fun notificationOpened_additionalData_isACopyTheBridgeCanConvert() {
        val data = mapOf("a" to "1")
        val copied = NotificationOpenedMapper.fields(result(additionalData = data))["additionalData"]
        assertTrue(copied is HashMap<*, *>)
        assertEquals(data, copied)
    }

    // MARK: - LogLevelMapper

    @Test
    fun logLevel_everyName_mapsInAnyCase() {
        for (level in PELogLevel.values()) {
            assertEquals(level, LogLevelMapper.map(level.name))
            assertEquals(level, LogLevelMapper.map(level.name.lowercase()))
        }
    }

    @Test
    fun logLevel_unknownOrNull_returnsNull() {
        assertNull(LogLevelMapper.map("LOUD"))
        assertNull(LogLevelMapper.map(""))
        assertNull(LogLevelMapper.map(null))
    }

    // MARK: - InAppMessageInsetsMapper

    @Test
    fun insets_roundToWholeDp() {
        assertEquals(PEIAMInsets(12, 35), InAppMessageInsetsMapper.map(11.6, 34.5))
    }

    @Test
    fun insets_zero_mapsToZero() {
        assertEquals(PEIAMInsets.ZERO, InAppMessageInsetsMapper.map(0.0, 0.0))
    }

    @Test
    fun insets_largeValues_arePassedThrough() {
        assertEquals(PEIAMInsets(5000, 0), InAppMessageInsetsMapper.map(5000.0, 0.0))
    }

    @Test
    fun insets_negativeOrNonFinite_returnNull() {
        assertNull(InAppMessageInsetsMapper.map(-1.0, 0.0))
        assertNull(InAppMessageInsetsMapper.map(0.0, -0.5))
        assertNull(InAppMessageInsetsMapper.map(Double.NaN, 0.0))
        assertNull(InAppMessageInsetsMapper.map(0.0, Double.POSITIVE_INFINITY))
    }
}
