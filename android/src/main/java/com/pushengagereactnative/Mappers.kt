package com.pushengagereactnative

import com.pushengage.pushengage.PushEngage
import com.pushengage.pushengage.iam.PEIAMInsets
import com.pushengage.pushengage.logging.PELogLevel
import com.pushengage.pushengage.model.PENotificationActionType
import com.pushengage.pushengage.model.PENotificationOpenResult
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure adaptation helpers that translate JS-supplied primitive values into
 * PushEngage SDK enums and types. Kept free of any SDK-state side effects so
 * they're directly testable on the JVM without a live SDK or Robolectric.
 */

object TriggerAlertTypeMapper {
    /**
     * Maps the JS string `"priceDrop"` to `priceDrop`; everything else
     * (including null and unknown values) defaults to `inventory`.
     */
    fun map(typeString: String?): PushEngage.TriggerAlertType =
        if (typeString == "priceDrop") {
            PushEngage.TriggerAlertType.priceDrop
        } else {
            PushEngage.TriggerAlertType.inventory
        }
}

object TriggerAlertAvailabilityMapper {
    /**
     * Maps a JS-supplied availability string to the matching enum value.
     * Returns null for null input, empty strings, or unknown values
     * (matching the prior inline try/catch on `valueOf`).
     */
    fun map(availabilityString: String?): PushEngage.TriggerAlertAvailabilityType? {
        if (availabilityString.isNullOrEmpty()) return null
        return try {
            PushEngage.TriggerAlertAvailabilityType.valueOf(availabilityString)
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}

object TriggerStatusMapper {
    /** Maps `true` → `enabled`, `false` → `disabled`. */
    fun map(status: Boolean): PushEngage.TriggerStatusType =
        if (status) PushEngage.TriggerStatusType.enabled
        else PushEngage.TriggerStatusType.disabled
}

object Iso8601DateParser {
    /**
     * Parses an ISO 8601 date string in the canonical JS form produced by
     * `Date.prototype.toISOString()`: `YYYY-MM-DDTHH:mm:ss.sssZ` (or any
     * equivalent offset, e.g. `+05:30`). The fractional-seconds segment and
     * the timezone designator are both required so the parser behaves
     * identically to the iOS side and never silently re-interprets a UTC
     * string as device-local time.
     *
     * Returns null for null input, empty strings, or formats that don't
     * match.
     */
    fun parse(value: String?): Date? {
        if (value.isNullOrEmpty()) return null
        return try {
            val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US)
            formatter.isLenient = false
            formatter.parse(value)
        } catch (e: Exception) {
            null
        }
    }
}

object BadgeCountCoercion {
    /**
     * Converts a JS-side `number` (Double on the Kotlin side) into the Int
     * the SDK expects. Non-finite or out-of-range input maps to 0 (which
     * clears the badge) for parity with iOS — Kotlin's `Double.toInt()`
     * would otherwise clamp Infinity to Int.MAX_VALUE, producing a nonsense
     * badge value.
     */
    fun fromDouble(count: Double): Int {
        if (!count.isFinite() ||
            count < Int.MIN_VALUE.toDouble() ||
            count > Int.MAX_VALUE.toDouble()
        ) {
            return 0
        }
        return count.toInt()
    }
}

object NotificationDataParser {
    /**
     * Real PushEngage notification data comes from an FCM payload, which is
     * capped at 4 KB. Anything far larger did not come from the SDK.
     */
    const val MAX_CHARS = 16 * 1024

    /**
     * Parses the JSON object a PushEngage notification click puts in the
     * deep-link intent's "data" extra. Returns an empty map for anything
     * else: non-JSON, larger than [MAX_CHARS], or nested deep enough to
     * overflow the stack (StackOverflowError is an Error, so it needs its
     * own catch).
     *
     * Values keep their JSON types, as in 1.1.0. PushEngage notifications
     * only carry strings; a host app's own deep links may carry numbers or
     * booleans. convertMapToWritable passes strings, numbers and booleans
     * to JS and omits nested objects, arrays and JSON null.
     */
    fun parse(raw: String): Map<String, Any> {
        if (raw.length > MAX_CHARS) return emptyMap()
        return try {
            val json = JSONObject(raw)
            json.keys().asSequence().associateWith { json.get(it) }
        } catch (e: Exception) {
            emptyMap()
        } catch (e: StackOverflowError) {
            emptyMap()
        }
    }
}

object LaunchIntentDataMapper {
    /**
     * When the native SDK does not open a notification's URL itself (none, a
     * blocked scheme, or one no app handles), it starts the app's launch
     * intent with the notification's data as a HashMap<String, String> in the
     * "data" extra. Another app can send any Serializable map there, so only
     * String entries are kept; anything else returns an empty map.
     */
    fun toStringMap(raw: Any?): Map<String, String> {
        val map = raw as? Map<*, *> ?: return emptyMap()
        return map.entries
            .filter { it.key is String && it.value is String }
            .associate { it.key as String to it.value as String }
    }
}

object NotificationOpenedMapper {
    /**
     * The onNotificationOpened payload for a tap. Absent values are left out
     * (JS reads them as null); additionalData is always present, empty when
     * the notification has none.
     */
    fun fields(result: PENotificationOpenResult): Map<String, Any> {
        val action = result.notificationAction
        val notification = result.notification
        val fields = linkedMapOf<String, Any>(
            "actionType" to if (action.actionType == PENotificationActionType.TAKEN) "taken" else "opened",
            "urlOpenedBySdk" to action.urlOpenedBySdk,
            "additionalData" to HashMap(notification.additionalData)
        )
        action.actionId?.let { fields["actionId"] = it }
        action.url?.let { fields["url"] = it }
        notification.tag?.takeIf { it.isNotEmpty() }?.let { fields["notificationId"] = it }
        notification.title?.let { fields["title"] = it }
        notification.body?.let { fields["body"] = it }
        return fields
    }
}

object LogLevelMapper {
    /**
     * Maps a JS level name (`"verbose"` … `"none"`, any case) to the SDK
     * level. Returns null for null or unknown names.
     */
    fun map(name: String?): PELogLevel? =
        name?.let { n -> PELogLevel.values().firstOrNull { it.name.equals(n, ignoreCase = true) } }
}

object InAppMessageInsetsMapper {
    /**
     * Converts JS top/bottom values (dp) into SDK insets, rounded to whole
     * dp. Returns null for negative or non-finite values. The SDK caps the
     * space at half the screen height, so large values are passed through.
     */
    fun map(top: Double, bottom: Double): PEIAMInsets? {
        if (!top.isFinite() || !bottom.isFinite() || top < 0 || bottom < 0) return null
        return PEIAMInsets(top.roundToInt(), bottom.roundToInt())
    }
}
