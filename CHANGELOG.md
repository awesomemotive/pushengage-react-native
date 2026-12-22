# Changelog

All notable changes to `@pushengage/pushengage-react-native` are documented here.

## [1.2.0]

Stability fixes for Android and iOS, plus a payload shape fix for notification events. On iOS the
native SDK now comes through Swift Package Manager (see Changed).

### Added

- **`setInAppMessageInsets({ top, bottom })`** keeps top and bottom banner in-app messages clear of
  your app's navigation, such as a tab bar, by adding fixed extra space (iOS points, Android dp).
  Works on Android, where values are rounded to whole dp and capped at half the screen height, and
  on iOS.
- **`onNotificationOpened(listener)`.** Delivers every notification tap as a `NotificationOpened`:
  whether the body or a button was tapped (`actionType`, `actionId`), the link of what was tapped
  (`url`), whether the SDK already opened that link (`urlOpenedBySdk`), and the notification's ID,
  title, body and additional data. Unlike `onValueChanged`, it also sees links the SDK opened in the
  browser and taps with no link. Taps before the first listener, such as the one that launched the
  app, are kept (up to 32). Sponsored notifications are not delivered.
- **`setLogLevel(level)` and `setLogHandler(handler)` (Android).** Set how much the native SDK logs
  (`'verbose'` to `'none'`), and send its log lines (level, tag, message, error) to your JS code
  instead of logcat; pass `null` to go back to logcat. On iOS both resolve `false`: the iOS SDK has
  only `enableLogging`.
- New exported types: `InAppMessageInsets`, `NotificationOpened`, `NotificationActionType`,
  `PushEngageLogLevel` and `PushEngageLogRecord`.

### Fixed

- **Android: the SDK builds on React Native 0.89 and later.** 1.1.0 failed to compile on React
  Native 0.89+ (Kotlin 2.3) with `Function invocation 'getCurrentActivity()' expected` in
  `PushengageReactNativeModule.kt`. `requestNotificationPermission` and `subscribe` now get the
  activity through `reactApplicationContext.currentActivity`, which builds on every supported React
  Native version.
- **Android: crash when the SDK reports an empty success response.** `sendGoal`, `sendTriggerEvent`,
  `addAlert` and `automatedNotification` crashed the app when the server answered with an empty body
  (HTTP 204 or a JSON `null`), and several methods crashed when a network error had no message.
  These now resolve or reject normally.
- **Android: malformed deep-link intents are handled safely.** A deep-link intent whose `data` extra
  is very deeply nested, over 16 KB, of an unexpected type or cannot be read is now delivered with
  `data: {}` or ignored. When the extra cannot be read or is too large, a warning with an `[RN]`
  prefix is logged under the `PushEngage` logcat tag.
- **Android: taps the SDK does not open itself now reach `onValueChanged`.** For a notification with
  no URL, a link type the SDK never opens (such as `content:`), or a link no app handles, the SDK
  opens your app's launch screen. Before, the app opened but `onValueChanged` stayed silent.
  `deepLink` is the notification's URL (`""` when it has none) and `data` is its additional data.
  This applies while the app is running or in the background; a tap that starts the app from a
  closed state is still not delivered on Android.
- **iOS: crash at launch with several queued notification taps.** Tapping two or more notifications
  before the app's JavaScript first loaded this package aborted the app. This is fixed: the first
  tap is still returned by `getInitialNotification`, but taps delivered before your first
  `onValueChanged` listener subscribes are not delivered to it.

### Changed

- **iOS: the native SDK comes through Swift Package Manager.** The PushEngage iOS SDK is not on
  CocoaPods from 1.2.0 (CocoaPods trunk became read-only on December 2, 2026; 1.1.0 is the last
  version there), so this package adds it with React Native's `spm_dependency`. You still run
  `pod install`, and any Podfile linkage works: React Native's default without `use_frameworks!`,
  static frameworks or dynamic frameworks. Remove any `pod 'PushEngage'` and
  `pod 'PushEngageExtension'` lines from your `Podfile`, and add the `PushEngageExtension` product
  of `https://github.com/awesomemotive/pushengage-ios-sdk.git` (Exact Version `1.3.0`) to your
  Notification Service and Content Extension targets in Xcode. See the README's "iOS: Swift Package
  Manager" section.
- **Native SDKs updated to Android 1.2.0 and iOS 1.3.0.** These carry the native security and
  crash-safety fixes: a bounded JSON parser for backend responses, notification-click URL scheme
  checks (on Android, `content:`, `file:`, `intent:`, `javascript:`, `data:` and `android-app:`
  links from a notification are no longer opened and your launch screen receives the URL instead;
  `tel:`, `sms:`, `mailto:` and `market:` still open the way a browser opens them; the
  notification's data now goes only to your own app), a locked-down In-App Messaging WebView
  (campaign JavaScript, forms and `http` images no longer work on either platform; dashboard-built
  messages are unaffected; YouTube videos play inside the message on iOS), no FCM token in logs,
  safer handling of malformed backend responses, and on iOS, a failure result instead of an error
  for NaN or infinite numbers in alert prices or attributes. The Android SDK now prints its logs
  without opting in: the full DEBUG flow in debuggable builds, warnings and errors in release
  builds; `enableLogging(false)` no longer silences it on Android. iOS 1.3.0 also makes In-App
  Messaging work in apps that link PassKit (Apple Pay), and `logout(['profile_id'])` clears the
  profile ID as expected.
- **`onFcmConfigError` now reports more than Firebase errors (Android).** Native 1.2.0 sends App ID
  and setup errors (`1xxx`), site or subscriber rejections by PushEngage (`2xxx`) and device
  conflicts (`3004`, and `3003` in debuggable builds) through the same listener, alongside the
  Firebase codes `5001`–`5004`, and `message` is now three lines: what happened, a `Fix:` line and a
  `Docs:` link. If your app treats every event as a Firebase misconfiguration, check `code` first.
  Being offline, notification permission not granted and notifications switched off are never
  reported.
- **`onFcmConfigError` now receives errors reported before your first listener (Android).** Errors
  such as an App ID problem found by a `setAppId` call at startup used to be dropped when no
  listener had subscribed yet. The native SDK now keeps the 32 most recent and this package delivers
  them when you first subscribe.
- **`onValueChanged` and `getInitialNotification` never send `null` fields.** `deepLink` is now `""`
  (not `null`) when a notification has no URL, and `data` is always an object (`{}` when there is
  none) on both platforms. Code that checked `deepLink === null` should check for an empty string
  instead.
- On Android, `onValueChanged` also fires for deep links that did not come from a PushEngage
  notification; treat `deepLink` and `data` as untrusted input. For those links `data` values keep
  their JSON types, as in 1.1.0: numbers (including integers above 2^31, now delivered instead of
  dropped) and booleans arrive as such, while nested objects, arrays and JSON `null` are omitted.
- On Android the wrapper logs a warning under the `PushEngage` tag, prefixed `[RN]`, when it drops a
  deep link's data or the link itself.

## [1.1.0]

Adds In-App Messaging and raises the minimum iOS version to 15.0.

### Minimum iOS raised to 15.0

This release pins the native iOS SDK **1.1.0**, which requires **iOS 15.0** (was 12.0). React Native
itself already requires iOS 15.1 on every version this package supports (React Native >= 0.78), so
apps on a supported React Native version need no change. Apps that must still support an older iOS
should stay on an earlier version of this package — older releases remain available but do not
receive In-App Messaging or later features. The Android minimum is unchanged.

### Added

- **In-App Messaging.** Campaigns are fetched from the dashboard, stored locally and shown inside
  the app, with no push subscription or notification permission required.
  - `triggerIAMEvent(eventName, parameters?)` — show event-driven campaigns. Parameters accept
    strings, numbers and booleans; values are stringified natively before trigger matching, so `2`
    matches a condition authored as `"2"`.
  - `onIAMCustomAction(callback)` — receive an `IAMCustomAction` (`actionId` plus string
    `parameters`) when the user taps a `custom`-type button. Route on `parameters.action` (the
    button's Action name on the dashboard); `actionId` is a dashboard-generated internal key.
    Buttons also support `open_url` (http/https only, opened externally), `dismiss` and
    `request_notification_permission`.
  - Audience targeting over device and subscriber-backed fields, per-campaign date windows,
    `one_time` / `capped` / `recurring` frequency caps, four display positions (`top`, `bottom`,
    `center`, `full`) with a priority queue, and impression/click analytics queued offline.

### Changed

- Native SDK pins raised: iOS to `1.1.0`, Android to `1.0.0` (the In-App Messaging releases of
  each).

## [1.0.1]

### Fixed

- `trackEvent` no longer breaks React Native codegen during iOS New Architecture `pod install` on
  React Native >= 0.84. The spec's parameter type was adjusted so codegen resolves it cleanly;
  `trackEvent({ ... })` calls are unchanged.

## [1.0.0]

Adds cold-boot notification recovery, badge control, subscriber identification, custom event
tracking, environment switching and FCM configuration diagnostics.

### Added

- `getInitialNotification()` — pull-based API to recover the cold-boot notification tap on iOS. Call
  once on startup in addition to subscribing via `onValueChanged`. Resolves `null` on Android
  (cold-boot deep links flow through the host activity's intent filter there).
- `setBadgeCount(count)` — iOS uses `UNUserNotificationCenter.setBadgeCount` (iOS 16+) with
  `applicationIconBadgeNumber` fallback; Android sets the badge on subsequent notifications.
- `setEnvironment(environment)` — switches the SDK between `"STAGING"` and `"PRODUCTION"` backends.
  Call **before** `setAppId`.
- `identify(fields)` / `logout(fieldNames)` — subscriber identification with the 12 predefined
  fields (Web SDK parity).
- `trackEvent(event)` — custom analytics events.
- `runConfigValidation(senderId, projectId)` — Android-only Firebase config validation. iOS resolves
  `true` as a no-op.
- `onFcmConfigError` EventEmitter — Android-only FCM config error stream. Native forwarding is
  auto-enabled on module load; subscribe directly via `PushEngage.onFcmConfigError(callback)` and
  call `subscription.remove()` to unsubscribe.
- `TrackEventPayload`, `IdentifyFields`, `Environment`, `InitialNotification`, `FcmConfigError` —
  exported TypeScript types so consumers can name and reuse the public shapes (state, props,
  callback parameters, action payloads) without copying them or reaching for `ReturnType<>` helpers.

### Changed

- **Breaking (minor).** `setSmallIconResource()` on iOS now resolves with `null` instead of `""`.
  The TypeScript signature is `Promise<string | null>`. Consumers checking `if (result === "")` will
  silently skip the new resolution — update to `if (result == null)` or `if (!result)`.
- `logout(fieldNames)` now rejects with a `TypeError` at the JS boundary when `fieldNames` is an
  array containing a non-string element. Previously iOS silently fell back to the default PII set
  and Android coerced each element via `.toString()` — divergent silent behavior replaced with a
  loud failure at the JS boundary. `identify` keeps relying on native-side validation (both natives
  agree on the 12-key whitelist with identical error messages, so no wrapper-level guard is needed).
- `setFcmConfigErrorListenerEnabled` is no longer exposed on the `PushEngage` object. Native
  forwarding is now enabled automatically on module load, so the toggle has no consumer purpose. The
  native and codegen-spec methods remain for internal use.
- Native dependencies bumped to PushEngage iOS SDK 1.0.0 and PushEngage Android SDK 0.1.0. iOS 1.0.0
  splits the SDK into two pods: `PushEngage` (app target) and `PushEngageExtension` (link it in
  notification service/content extension targets).

### Fixed

- **iOS cold-boot notifications lost.** Tapping a notification while the app was force-quit silently
  dropped the deep link because `setNotificationOpenHandler` fired before JS could subscribe to the
  `onValueChanged` EventEmitter. Resolved via the new `MessageBuffer` slot/queue exposed through
  `getInitialNotification()`.
- **Android double-resume crash.** Resolved upstream in PushEngage Android SDK 0.1.0; this release
  picks up the fix.
- `setBadgeCount` no longer crashes on `NaN`, `±Infinity`, or out-of-`Int`-range values from the JS
  bridge — `BadgeCountCoercion.fromDouble` guards `isFinite` and the `Int.min/max` range, returning
  `0` (badge cleared) for invalid input.

## [0.0.3]

### Added

- `requestNotificationPermission()` — requests notification permission; resolves `Promise<boolean>`.
- `getNotificationPermissionStatus()` — current permission status (`"granted"`, `"denied"` or
  `"notYetRequested"`).
- `getSubscriptionStatus()` — whether the user is subscribed to push notifications.
- `getSubscriptionNotificationStatus()` — whether the user can receive notifications (subscribed and
  permission granted).
- `getSubscriberId()` — the subscriber ID, or `null`.
- `subscribe()` / `unsubscribe()` — subscribe or unsubscribe the user programmatically.

### Changed

- Native SDK pins raised to PushEngage iOS SDK 0.0.6 and Android SDK 0.0.6.

## [0.0.2]

### Changed

- Supports React Native 0.78.0. The `react-native` peer dependency is now `>=0.78.0`.

## [0.0.1]

Initial release.
