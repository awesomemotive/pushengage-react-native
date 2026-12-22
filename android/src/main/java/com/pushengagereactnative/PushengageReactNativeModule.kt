package com.pushengagereactnative

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import com.facebook.react.bridge.ActivityEventListener
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.Callback
import com.pushengagereactnative.NativePushengageReactNativeSpec
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReadableArray
import com.facebook.react.bridge.ReadableMap
import com.facebook.react.bridge.WritableMap
import com.facebook.react.module.annotations.ReactModule
import com.pushengage.pushengage.Callbacks.FcmConfigErrorListener
import com.pushengage.pushengage.Callbacks.PushEngageLogHandler
import com.pushengage.pushengage.Callbacks.PushEngageNotificationOpenHandler
import com.pushengage.pushengage.Callbacks.PushEngagePermissionCallback
import com.pushengage.pushengage.Callbacks.PushEngageResponseCallback
import com.pushengage.pushengage.PushEngage
import com.pushengage.pushengage.helper.PEConstants
import com.pushengage.pushengage.helper.PEPrefs
import com.pushengage.pushengage.iam.PEIAMInsets
import com.pushengage.pushengage.iam.PEIAMInsetsProvider
import com.pushengage.pushengage.iam.action.IAMCustomActionHandler
import com.pushengage.pushengage.model.request.AddDynamicSegmentRequest
import com.pushengage.pushengage.model.request.Goal
import com.pushengage.pushengage.model.request.TrackEvent
import com.pushengage.pushengage.model.request.TriggerAlert
import com.pushengage.pushengage.model.request.TriggerCampaign
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale


@ReactModule(name = PushengageReactNativeModule.NAME)
class PushengageReactNativeModule(reactContext: ReactApplicationContext) :
        NativePushengageReactNativeSpec(reactContext), ActivityEventListener {

  // onNotificationOpened replay: taps wait here until JS subscribes (index.tsx
  // calls setNotificationOpenedListenerEnabled(true) on the first listener).
  // Declared before init, because the SDK can hand over kept taps while the
  // handler is being set.
  private val notificationOpenedLock = Any()
  private var notificationOpenedForwarding = false
  private val pendingNotificationOpens = ArrayDeque<Map<String, Any>>()

  // Native SDK log lines for a JS log handler. The SDK calls this
  // synchronously on whichever thread logged. Uses android.util.Log only for
  // its own failures, so it can never log through itself.
  private val logHandler = PushEngageLogHandler { level, tag, message, throwable ->
    try {
      emitOnLog(
              Arguments.createMap().apply {
                putString("level", level.name.lowercase(Locale.ROOT))
                putString("tag", tag)
                putString("message", message)
                if (throwable != null) putString("error", Log.getStackTraceString(throwable))
              }
      )
    } catch (e: RuntimeException) {
      Log.w(LOG_TAG, "[RN] Could not forward a log line to JS", e)
    }
  }

  init {
    reactContext.addActivityEventListener(this)

    // Every notification tap, with its link and whether the SDK opened it.
    // The SDK keeps taps that arrive before a handler is set (such as the tap
    // that started the app) and hands them over on the main thread.
    PushEngage.setNotificationOpenHandler(
            PushEngageNotificationOpenHandler { result ->
              deliverNotificationOpened(NotificationOpenedMapper.fields(result))
            }
    )
  }

  private fun deliverNotificationOpened(fields: Map<String, Any>) {
    synchronized(notificationOpenedLock) {
      if (notificationOpenedForwarding) {
        emitNotificationOpened(fields)
      } else {
        if (pendingNotificationOpens.size >= MAX_PENDING_EVENTS) pendingNotificationOpens.removeFirst()
        pendingNotificationOpens.addLast(fields)
      }
    }
  }

  // Emits inside the lock so queued taps reach JS before newer ones.
  override fun setNotificationOpenedListenerEnabled(enabled: Boolean) {
    synchronized(notificationOpenedLock) {
      notificationOpenedForwarding = enabled
      if (!enabled) return
      val queued = pendingNotificationOpens.toList()
      pendingNotificationOpens.clear()
      queued.forEach { emitNotificationOpened(it) }
    }
  }

  private fun emitNotificationOpened(fields: Map<String, Any>) {
    try {
      emitOnNotificationOpened(convertMapToWritable(fields))
    } catch (e: RuntimeException) {
      Log.w(LOG_TAG, "[RN] Could not deliver a notification tap to JS", e)
    }
  }

  override fun setLogLevel(level: String?, promise: Promise?) {
    val parsed = LogLevelMapper.map(level)
    if (parsed == null) {
      promise?.reject("400", "Unknown log level: $level")
      return
    }
    PushEngage.setLogLevel(parsed)
    promise?.resolve(true)
  }

  override fun setLogHandlerEnabled(enabled: Boolean, promise: Promise?) {
    PushEngage.setLogHandler(if (enabled) logHandler else null)
    promise?.resolve(true)
  }

  override fun invalidate() {
    // The SDK keeps later taps until a handler is set again, and logs go back
    // to logcat: nothing can receive either once the module is gone.
    PushEngage.setNotificationOpenHandler(null)
    PushEngage.setLogHandler(null)
    synchronized(notificationOpenedLock) {
      notificationOpenedForwarding = false
      pendingNotificationOpens.clear()
    }
    super.invalidate()
  }

  override fun setFcmConfigErrorListenerEnabled(enabled: Boolean) {
    if (enabled) {
      PushEngage.setFcmConfigErrorListener(
              FcmConfigErrorListener { errorCode, message ->
                val payload =
                        Arguments.createMap().apply {
                          putInt("code", errorCode)
                          putString("message", message)
                        }
                emitOnFcmConfigError(payload)
              }
      )
    } else {
      PushEngage.setFcmConfigErrorListener(null)
    }
  }

  override fun setIAMCustomActionHandlerEnabled(enabled: Boolean) {
    if (enabled) {
      PushEngage.setIAMCustomActionHandler(
              object : IAMCustomActionHandler {
                override fun onCustomAction(actionId: String, parameters: Map<String, Any>) {
                  // The JS contract types parameters as {[key: string]: string};
                  // stringify values so mixed native payloads stay in contract.
                  val params = Arguments.createMap()
                  parameters.forEach { (key, value) -> params.putString(key, value.toString()) }
                  val payload =
                          Arguments.createMap().apply {
                            putString("actionId", actionId)
                            putMap("parameters", params)
                          }
                  emitOnIAMCustomAction(payload)
                }
              }
      )
    } else {
      PushEngage.setIAMCustomActionHandler(null)
    }
  }

  override fun triggerIAMEvent(
          eventName: String?,
          parameters: ReadableMap?,
          promise: Promise?
  ) {
    if (eventName.isNullOrEmpty()) {
      promise?.reject("400", "Event name is required")
      return
    }
    // ReadableMap.toHashMap() yields HashMap<String, Any?> — the SDK wants
    // Map<String, Object>, so drop nulls before passing it on.
    val params: Map<String, Any>? = parameters?.toHashMap()
            ?.entries
            ?.mapNotNull { (k, v) -> v?.let { k to it } }
            ?.toMap()
    PushEngage.triggerIAMEvent(
            eventName,
            params,
            object : PushEngageResponseCallback {
              override fun onSuccess(responseObject: Any?) {
                promise?.resolve("In-app message event triggered successfully")
              }

              override fun onFailure(errorCode: Int?, errorMessage: String?) {
                promise?.reject(
                        errorCode?.toString() ?: "TRIGGER_IN_APP_EVENT_ERROR",
                        errorMessage ?: "Failed to trigger in-app message event"
                )
              }
            }
    )
  }

  override fun setInAppMessageInsets(top: Double, bottom: Double, promise: Promise?) {
    val insets = InAppMessageInsetsMapper.map(top, bottom)
    if (insets == null) {
      promise?.reject("400", "top and bottom must be finite and not negative")
      return
    }
    // Fixed extra space in dp: the SDK applies top to top banners and bottom
    // to bottom banners, and caps it at half the screen. 0 and 0 removes the
    // provider: the standard layout.
    PushEngage.setIAMInsetsProvider(
            if (insets == PEIAMInsets.ZERO) null else PEIAMInsetsProvider { insets }
    )
    promise?.resolve(true)
  }

  override fun getName(): String {
    return NAME
  }

  override fun setAppId(appId: String?) {
    PushEngage.Builder().addContext(reactApplicationContext).setAppId(appId).build()
    // setWrapperVersion requires the SDK to be initialized via Builder.build()
    // (returns silently otherwise), so we call it here rather than in init.
    PushEngage.setWrapperVersion(WRAPPER_VERSION)
  }

  // The Android SDK doesn't expose a public setEnvironment yet, so we reach
  // into PEPrefs the same way the native demo's PEApplication does. Must be
  // called before setAppId — the RestClient reads the env on every request,
  // but the base URLs are cached on first Builder.build().
  override fun setEnvironment(environment: String?) {
    val normalized = when (environment?.uppercase()) {
      "STAGING", "STG" -> PEConstants.STG
      else -> PEConstants.PROD
    }
    PEPrefs(reactApplicationContext).setEnvironment(normalized)
  }

  override fun getSdkVersion(): String {
    return WRAPPER_VERSION
  }

  override fun setSmallIconResource(resourceName: String?, promise: Promise?) {
    PushEngage.setSmallIconResource(resourceName)
    promise?.resolve(null)
  }

  override fun getDeviceTokenHash(promise: Promise?) {
    promise?.resolve(PushEngage.getDeviceTokenHash())
  }

  override fun enableLogging(shouldEnable: Boolean) {
    PushEngage.enableLogging(shouldEnable)
  }

  override fun setBadgeCount(count: Double) {
    PushEngage.setBadgeCount(BadgeCountCoercion.fromDouble(count))
  }

  override fun automatedNotification(status: Boolean, promise: Promise?) {
    PushEngage.automatedNotification(
            TriggerStatusMapper.map(status),
            object : PushEngageResponseCallback {
              override fun onSuccess(responseObject: Any?) {
                promise?.resolve(
                        "Automated notification ${if (status) "enabled" else "disabled"} successfully"
                )
              }

              override fun onFailure(errorCode: Int?, errorMessage: String?) {
                promise?.reject(errorCode?.toString() ?: "FAILURE", errorMessage ?: "Trigger enabled failed")
              }
            }
    )
  }

  @Suppress("UNCHECKED_CAST")
  override fun sendTriggerEvent(trigger: ReadableMap?, promise: Promise?) {
    val triggerCampaign =
            TriggerCampaign(
                    campaignName = trigger?.getString("campaignName") ?: "",
                    eventName = trigger?.getString("eventName") ?: "",
                    referenceId = trigger?.getString("referenceId"),
                    profileId = trigger?.getString("profileId"),
                    data = trigger?.getMap("data")?.toHashMap() as? Map<String, String>
            )
    PushEngage.sendTriggerEvent(
            triggerCampaign,
            object : PushEngageResponseCallback {
              override fun onSuccess(responseObject: Any?) {
                promise?.resolve("Trigger sent successfully")
              }

              override fun onFailure(errorCode: Int?, errorMessage: String?) {
                promise?.reject(errorCode?.toString() ?: "FAILURE", errorMessage ?: "Trigger sending failed")
              }
            }
    )
  }

  override fun sendGoal(goal: ReadableMap?, promise: Promise?) {
    val goal =
            Goal(
                    name = goal?.getString("name") ?: "",
                    count = if (goal?.hasKey("count") == true && !goal.isNull("count")) {
                              try {
                                goal.getInt("count")
                              } catch (e: Exception) {
                                null
                              }
                            } else {
                              null
                            },
                    value = if (goal?.hasKey("value") == true && !goal.isNull("value")) {
                              try {
                                goal.getDouble("value")
                              } catch (e: Exception) {
                                null
                              }
                            } else {
                              null
                            },
            )
    PushEngage.sendGoal(
            goal,
            object : PushEngageResponseCallback {
              override fun onSuccess(responseObject: Any?) {
                promise?.resolve("Goal sent successfully")
              }

              override fun onFailure(errorCode: Int?, errorMessage: String?) {
                promise?.reject(errorCode?.toString() ?: "FAILURE", errorMessage ?: "Goal sending failed")
              }
            }
    )
  }

  @Suppress("UNCHECKED_CAST")
  override fun addAlert(alert: ReadableMap?, promise: Promise?) {
    val alert =
            TriggerAlert(
                    type = getAlertType(alert?.getString("type") ?: ""),
                    productId = alert?.getString("productId") ?: "",
                    link = alert?.getString("link") ?: "",
                    price = if (alert?.hasKey("price") == true && !alert.isNull("price")) {
                      try {
                        alert.getDouble("price")
                      } catch (e: Exception) {
                        0.0
                      }
                    } else {
                      0.0
                    },
                    variantId = alert?.getString("variantId")?.takeIf { it.isNotEmpty() },
                    expiryTimestamp = Iso8601DateParser.parse(alert?.getString("expiryTimestamp")),
                    alertPrice = if (alert?.hasKey("alertPrice") == true && !alert.isNull("alertPrice")) {
                      try {
                        alert.getDouble("alertPrice")
                      } catch (e: Exception) {
                        null
                      }
                    } else {
                      null
                    },
                    availability = TriggerAlertAvailabilityMapper.map(alert?.getString("availability")),
                    profileId = alert?.getString("profileId")?.takeIf { it.isNotEmpty() },
                    mrp = if (alert?.hasKey("mrp") == true && !alert.isNull("mrp")) {
                      try {
                        alert.getDouble("mrp")
                      } catch (e: Exception) {
                        null
                      }
                    } else {
                      null
                    },
                    data = alert?.getMap("data")?.toHashMap() as? Map<String, String>
            )
    PushEngage.addAlert(
            alert,
            object : PushEngageResponseCallback {
              override fun onSuccess(responseObject: Any?) {
                promise?.resolve("Alert added successfully")
              }

              override fun onFailure(errorCode: Int?, errorMessage: String?) {
                promise?.reject(errorCode?.toString() ?: "FAILURE", errorMessage ?: "Alert sending failed")
              }
            }
    )
  }

  override fun getSubscriberDetails(values: ReadableArray?, promise: Promise?) {
    val subscriberAttributes = values?.toArrayList()?.map { it.toString() }

    // First check subscription status
    PushEngage.getSubscriptionStatus(object : PushEngageResponseCallback {
      override fun onSuccess(result: Any?) {
        val isSubscribed = result as? Boolean ?: false
        if (isSubscribed) {
          // User is subscribed, proceed with getting subscriber details
          PushEngage.getSubscriberDetails(
                  subscriberAttributes,
                  object : PushEngageResponseCallback {
                    override fun onSuccess(responseObject: Any?) {
                      try {
                        when (responseObject) {
                          null -> promise?.resolve(null)
                          is Map<*, *> -> promise?.resolve(convertMapToWritable(responseObject))
                          else -> promise?.resolve(null)
                        }
                      } catch (e: Exception) {
                        promise?.reject("ERROR", "Failed to convert response", e)
                      }
                    }

                    override fun onFailure(errorCode: Int?, errorMessage: String?) {
                      promise?.reject(errorCode?.toString() ?: "FAILURE", errorMessage ?: "Failed retrieving subscriber details")
                    }
                  }
          )
        } else {
          promise?.reject("FAILURE", "Failed retrieving subscriber details")
        }
      }

      override fun onFailure(errorCode: Int?, errorMessage: String?) {
        promise?.reject("FAILURE", "Failed retrieving subscriber details")
      }
    })
  }

  override fun requestNotificationPermission(promise: Promise?) {
    val activity = reactApplicationContext.currentActivity

    if (activity == null) {
      promise?.reject("ACTIVITY_NOT_AVAILABLE", "Activity not available")
      return
    }

    // Ensure we're on the main thread
    Handler(Looper.getMainLooper()).post {
      try {
        PushEngage.requestNotificationPermission(activity as ComponentActivity,
          object : PushEngagePermissionCallback {
            override fun onPermissionResult(granted: Boolean, error: Error?) {
              if (error != null) {
                promise?.reject("PERMISSION_ERROR", error.message, error)
              } else {
                promise?.resolve(granted)
              }
            }
          }
        )
      } catch (e: Exception) {
        promise?.reject("PERMISSION_REQUEST_FAILED", "Failed to request permission: ${e.message}", e)
      }
    }
  }

  override fun getNotificationPermissionStatus(): String {
    return PushEngage.getNotificationPermissionStatus()
  }

  // No-op: Android delivers launch notifications via the host activity's
  // deep-link intent, not through this bridge.
  override fun getInitialNotification(promise: Promise?) {
    promise?.resolve(null)
  }

  override fun getSubscriptionStatus(promise: Promise?) {
    PushEngage.getSubscriptionStatus(object : PushEngageResponseCallback {
      override fun onSuccess(result: Any?) {
        val isSubscribed = result as? Boolean ?: false
        promise?.resolve(isSubscribed)
      }

      override fun onFailure(errorCode: Int?, errorMessage: String?) {
        promise?.reject(errorCode?.toString() ?: "SUBSCRIPTION_STATUS_ERROR", errorMessage ?: "Failed to get subscription status")
      }
    })
  }

  override fun getSubscriptionNotificationStatus(promise: Promise?) {
    PushEngage.getSubscriptionNotificationStatus(object : PushEngageResponseCallback {
      override fun onSuccess(result: Any?) {
        val canReceiveNotifications = result as? Boolean ?: false
        promise?.resolve(canReceiveNotifications)
      }

      override fun onFailure(errorCode: Int?, errorMessage: String?) {
        promise?.reject(errorCode?.toString() ?: "SUBSCRIPTION_NOTIFICATION_STATUS_ERROR", errorMessage ?: "Failed to get subscription notification status")
      }
    })
  }

  override fun getSubscriberId(promise: Promise?) {
    PushEngage.getSubscriberId(object : PushEngageResponseCallback {
      override fun onSuccess(result: Any?) {
        val subscriberId = result as? String
        promise?.resolve(subscriberId)
      }

      override fun onFailure(errorCode: Int?, errorMessage: String?) {
        promise?.reject(errorCode?.toString() ?: "SUBSCRIBER_ID_ERROR", errorMessage ?: "Failed to get subscriber ID")
      }
    })
  }

  override fun unsubscribe(promise: Promise?) {
    PushEngage.unsubscribe(object : PushEngageResponseCallback {
      override fun onSuccess(result: Any?) {
        promise?.resolve(null)
      }

      override fun onFailure(errorCode: Int?, errorMessage: String?) {
        promise?.reject(errorCode?.toString() ?: "UNSUBSCRIBE_ERROR", errorMessage ?: "Failed to unsubscribe")
      }
    })
  }

  override fun subscribe(promise: Promise?) {
    val activity = reactApplicationContext.currentActivity
    if (activity == null) {
      promise?.reject("ACTIVITY_NOT_AVAILABLE", "Activity not available")
      return
    }

    Handler(Looper.getMainLooper()).post {
      try {
        PushEngage.subscribe(activity as ComponentActivity, object : PushEngageResponseCallback {
          override fun onSuccess(result: Any?) {
            promise?.resolve(null)
          }

          override fun onFailure(errorCode: Int?, errorMessage: String?) {
            promise?.reject(errorCode?.toString() ?: "SUBSCRIBE_ERROR", errorMessage ?: "Failed to subscribe")
          }
        })
      } catch (e: Exception) {
        promise?.reject("SUBSCRIBE_EXCEPTION", "Failed to subscribe: ${e.message}", e)
      }
    }
  }

  private fun convertMapToWritable(map: Map<*, *>): WritableMap {
    val writableMap = Arguments.createMap()
    map.forEach { (key, value) ->
      when (value) {
        is String -> writableMap.putString(key.toString(), value)
        is Int -> writableMap.putInt(key.toString(), value)
        // org.json and Gson return Long for integers above Int.MAX_VALUE.
        is Long -> writableMap.putDouble(key.toString(), value.toDouble())
        is Double -> writableMap.putDouble(key.toString(), value)
        is Boolean -> writableMap.putBoolean(key.toString(), value)
        is Map<*, *> -> writableMap.putMap(key.toString(), convertMapToWritable(value))
        null -> writableMap.putNull(key.toString())
      }
    }
    return writableMap
  }

  override fun getSubscriberAttributes(promise: Promise?) {
    PushEngage.getSubscriberAttributes(
            object : PushEngageResponseCallback {
              override fun onSuccess(responseObject: Any?) {
                try {
                  when (responseObject) {
                    null -> promise?.resolve(null)
                    is Map<*, *> -> promise?.resolve(convertMapToWritable(responseObject))
                    else -> promise?.resolve(null)
                  }
                } catch (e: Exception) {
                  promise?.reject("ERROR", "Failed to convert response", e)
                }
              }

              override fun onFailure(errorCode: Int?, errorMessage: String?) {
                promise?.reject(errorCode?.toString() ?: "FAILURE", errorMessage ?: "Failed to retrieve subscriber attributes")
              }
            }
    )
  }

  override fun addSegment(segments: ReadableArray?, promise: Promise?) {
    val segmentList = segments?.toArrayList()?.map { it.toString() }
    PushEngage.addSegment(
            segmentList,
            object : PushEngageResponseCallback {
              override fun onSuccess(responseObject: Any?) {
                promise?.resolve("Subscriber added to segment(s) successfully")
              }

              override fun onFailure(errorCode: Int?, errorMessage: String?) {
                promise?.reject(errorCode?.toString() ?: "FAILURE", errorMessage ?: "Failed to add subscriber to segment")
              }
            }
    )
  }

  override fun removeSegment(segments: ReadableArray?, promise: Promise?) {
    val segmentList = segments?.toArrayList()?.map { it.toString() }
    PushEngage.removeSegment(
            segmentList,
            object : PushEngageResponseCallback {
              override fun onSuccess(responseObject: Any?) {
                promise?.resolve("Subscriber removed from segment(s) successfully")
              }

              override fun onFailure(errorCode: Int?, errorMessage: String?) {
                promise?.reject(errorCode?.toString() ?: "FAILURE", errorMessage ?: "Failed to remove subscriber from segment(s)")
              }
            }
    )
  }

  override fun addDynamicSegment(segments: ReadableArray?, promise: Promise?) {
    val dynamicSegments: MutableList<AddDynamicSegmentRequest.Segment> = ArrayList()
    try {
      @Suppress("UNCHECKED_CAST")
      val segmentsList = segments?.toArrayList()?.map { it as Map<String, Any> }
      segmentsList?.forEach { map ->
        val segment = AddDynamicSegmentRequest().Segment()
        segment.name = map["name"] as String
        segment.duration = (map["duration"] as Number).toLong()
        dynamicSegments.add(segment)
      }
    } catch (e: Exception) {
      promise?.reject("INVALID_ARGUMENT", "Missing required arguments")
      return
    }
    PushEngage.addDynamicSegment(
            dynamicSegments,
            object : PushEngageResponseCallback {
              override fun onSuccess(responseObject: Any?) {
                promise?.resolve("Subscriber added to dynamic segment successfully")
              }

              override fun onFailure(errorCode: Int?, errorMessage: String?) {
                promise?.reject(errorCode?.toString() ?: "FAILURE", errorMessage ?: "Failed to add subscriber to dynamic segment(s)")
              }
            }
    )
  }

  @Suppress("UNCHECKED_CAST")
  override fun addSubscriberAttributes(attributes: ReadableMap?, promise: Promise?) {
    try {
      val jsonObject = JSONObject(attributes?.toHashMap() as Map<String, String>)
      PushEngage.addSubscriberAttributes(
              jsonObject,
              object : PushEngageResponseCallback {
                override fun onSuccess(responseObject: Any?) {
                  promise?.resolve("Subscriber attribute(s) added successfully")
                }

                override fun onFailure(errorCode: Int?, errorMessage: String?) {
                  promise?.reject(errorCode?.toString() ?: "FAILURE", errorMessage ?: "Failed to add subscriber attribute(s)")
                }
              }
      )
    } catch (e: Exception) {
      promise?.reject("INVALID_ARGUMENT", "Missing required arguments")
    }
  }

  override fun deleteSubscriberAttributes(attributes: ReadableArray?, promise: Promise?) {
    val attributeList = attributes?.toArrayList()?.map { it.toString() }
    PushEngage.deleteSubscriberAttributes(
            attributeList,
            object : PushEngageResponseCallback {
              override fun onSuccess(responseObject: Any?) {
                promise?.resolve("Subscriber attribute(s) deleted successfully")
              }

              override fun onFailure(errorCode: Int?, errorMessage: String?) {
                promise?.reject(errorCode?.toString() ?: "FAILURE", errorMessage ?: "Failed to delete subscriber attribute(s)")
              }
            }
    )
  }

  override fun addProfileId(profileId: String?, promise: Promise?) {
    PushEngage.addProfileId(
            profileId,
            object : PushEngageResponseCallback {
              override fun onSuccess(responseObject: Any?) {
                promise?.resolve("Profile Id added successfully")
              }

              override fun onFailure(errorCode: Int?, errorMessage: String?) {
                promise?.reject(errorCode?.toString() ?: "FAILURE", errorMessage ?: "Failed to add profile Id")
              }
            }
    )
  }

  @Suppress("UNCHECKED_CAST")
  override fun setSubscriberAttributes(attributes: ReadableMap?, promise: Promise?) {
    try {
      val jsonObject = JSONObject(attributes?.toHashMap() as Map<String, String>)
      PushEngage.setSubscriberAttributes(
              jsonObject,
              object : PushEngageResponseCallback {
                override fun onSuccess(responseObject: Any?) {
                  promise?.resolve("Subscriber attribute(s) set successfully")
                }

                override fun onFailure(errorCode: Int?, errorMessage: String?) {
                  promise?.reject(errorCode?.toString() ?: "FAILURE", errorMessage ?: "Failed to set subscriber attribute(s)")
                }
              }
      )
    } catch (e: Exception) {
      promise?.reject("400", "Invalid input")
    }
  }

  override fun identify(fields: ReadableMap?, promise: Promise?) {
    if (fields == null) {
      promise?.reject("400", "fields cannot be null")
      return
    }
    try {
      val jsonObject = JSONObject(fields.toHashMap())
      PushEngage.identify(
              jsonObject,
              object : PushEngageResponseCallback {
                override fun onSuccess(responseObject: Any?) {
                  promise?.resolve(null)
                }

                override fun onFailure(errorCode: Int?, errorMessage: String?) {
                  promise?.reject(
                          errorCode?.toString() ?: "IDENTIFY_ERROR",
                          errorMessage ?: "Identify failed"
                  )
                }
              }
      )
    } catch (e: Exception) {
      promise?.reject("400", "Invalid identify payload: ${e.message}")
    }
  }

  override fun logout(fieldNames: ReadableArray?, promise: Promise?) {
    val names = fieldNames?.toArrayList()?.map { it.toString() }
    PushEngage.logout(
            names,
            object : PushEngageResponseCallback {
              override fun onSuccess(responseObject: Any?) {
                promise?.resolve(null)
              }

              override fun onFailure(errorCode: Int?, errorMessage: String?) {
                promise?.reject(
                        errorCode?.toString() ?: "LOGOUT_ERROR",
                        errorMessage ?: "Logout failed"
                )
              }
            }
    )
  }

  override fun trackEvent(event: ReadableMap?, promise: Promise?) {
    val eventName = event?.getString("eventName")?.takeIf { it.isNotEmpty() }
    if (eventName == null) {
      promise?.reject("400", "Missing required eventName")
      return
    }
    // ReadableMap.toHashMap() yields HashMap<String, Any?> — TrackEvent's
    // data field wants Map<String, Any>, so drop nulls before passing it on.
    val data: Map<String, Any>? = event.getMap("data")
            ?.toHashMap()
            ?.entries
            ?.mapNotNull { (k, v) -> v?.let { k to it } }
            ?.toMap()
    val profileId = event.getString("profileId")?.takeIf { it.isNotEmpty() }
    val provider = event.getString("provider")?.takeIf { it.isNotEmpty() }
    val eventType = event.getString("eventType")?.takeIf { it.isNotEmpty() }

    val trackEvent = TrackEvent(
            eventName = eventName,
            data = data,
            profileId = profileId,
            provider = provider,
            eventType = eventType
    )
    PushEngage.trackEvent(
            trackEvent,
            object : PushEngageResponseCallback {
              override fun onSuccess(responseObject: Any?) {
                promise?.resolve(null)
              }

              override fun onFailure(errorCode: Int?, errorMessage: String?) {
                promise?.reject(
                        errorCode?.toString() ?: "TRACK_EVENT_ERROR",
                        errorMessage ?: "Track event failed"
                )
              }
            }
    )
  }

  // Native runConfigValidation returns `true` when a mismatch is detected.
  // We invert that here so the JS-facing contract — "did config validation
  // pass?" — matches the iOS no-op semantics of resolving `true`.
  override fun runConfigValidation(senderId: String?, projectId: String?, promise: Promise?) {
    try {
      @Suppress("RestrictedApi")
      val mismatch = PushEngage.runConfigValidation(senderId, projectId)
      promise?.resolve(!mismatch)
    } catch (e: Exception) {
      promise?.reject("CONFIG_VALIDATION_ERROR", e.message ?: "Config validation threw", e)
    }
  }

  override fun onActivityResult(activity: Activity, requestCode: Int, resultCode: Int, data: Intent?) {}

  override fun onNewIntent(intent: Intent) {
    handleIntent(intent)
  }

  // Any app on the device can send an intent to the host's exported
  // activity, so nothing read from it may throw out of onNewIntent: React
  // Native rethrows there and the host app crashes.
  private fun handleIntent(intent: Intent) {
    try {
      when (intent.action) {
        Intent.ACTION_VIEW -> handleDeepLinkIntent(intent)
        // A tap whose URL the SDK does not open (none, a blocked scheme, or
        // one no app handles) starts the app's launch intent with the URL and
        // data as extras. A plain launcher start has neither.
        Intent.ACTION_MAIN -> {
          if (!intent.hasExtra(PEConstants.URL_EXTRA) && !intent.hasExtra(PEConstants.DATA_EXTRA)) return
          val url = try {
            intent.getStringExtra(PEConstants.URL_EXTRA)
          } catch (e: RuntimeException) {
            null
          }
          val writableMap =
                  Arguments.createMap().apply {
                    putString("deepLink", url ?: "")
                    putMap("data", convertMapToWritable(LaunchIntentDataMapper.toStringMap(readLaunchData(intent))))
                  }
          emitOnValueChanged(writableMap)
        }
      }
    } catch (e: RuntimeException) {
      // Drop a malformed intent rather than crash the host app.
      Log.w(LOG_TAG, "[RN] Dropped a deep-link intent that could not be delivered to JS", e)
    }
  }

  private fun handleDeepLinkIntent(intent: Intent) {
    val data = intent.data ?: return
    // getStringExtra never hands back a non-String value, but unparceling
    // an extra of a class this app lacks still throws, so a bad extra just
    // means no data.
    val rawData = try {
      intent.getStringExtra("data")
    } catch (e: RuntimeException) {
      Log.w(LOG_TAG, "[RN] Could not read the deep-link data extra; delivering the link with data {}", e)
      null
    }
    if (rawData != null && rawData.length > NotificationDataParser.MAX_CHARS) {
      Log.w(LOG_TAG, "[RN] Deep-link data extra is over ${NotificationDataParser.MAX_CHARS} chars (${rawData.length}); delivering the link with data {}")
    }
    val writableMap =
            Arguments.createMap().apply {
              putString("deepLink", data.toString())
              // Always send data: the JS type promises a map. An intent
              // without the extra (or with a bad one) gets an empty map.
              putMap("data", convertMapToWritable(rawData?.let { NotificationDataParser.parse(it) } ?: emptyMap<String, Any>()))
            }
    emitOnValueChanged(writableMap)
  }

  @Suppress("DEPRECATION")
  private fun readLaunchData(intent: Intent): Any? =
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        // Checks the class before deserializing anything.
        intent.getSerializableExtra(PEConstants.DATA_EXTRA, HashMap::class.java)
      } else {
        intent.getSerializableExtra(PEConstants.DATA_EXTRA)
      }
    } catch (e: RuntimeException) {
      Log.w(LOG_TAG, "[RN] Could not read the launch intent's data extra; delivering the tap with data {}", e)
      null
    }

  private fun getAlertType(type: String): PushEngage.TriggerAlertType =
    TriggerAlertTypeMapper.map(type)

  companion object {
    const val NAME = "PushengageReactNative"

    // Same tag as the native SDK, so wrapper warnings show up next to its logs.
    private const val LOG_TAG = "PushEngage"

    // Bridge version reported to the backend via setWrapperVersion and
    // returned from getSdkVersion. Kept in sync with package.json.
    private const val WRAPPER_VERSION = "1.2.0"

    // Cap on taps kept before JS subscribes: an app that never listens must
    // not keep them for the process lifetime. Oldest drop first.
    private const val MAX_PENDING_EVENTS = 32
  }
}
