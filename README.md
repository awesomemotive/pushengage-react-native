<p align="center">
  <a href="https://www.pushengage.com">
    <img src="https://assetscdn.pushengage.com/site_assets/img/pushengage-logo.png" width="300" alt="PushEngage"/>
  </a>
</p>

<p align="center">
  <strong>React Native Push Notification SDK</strong><br/>
  Add cross-platform push notifications to your React Native app.
</p>

<p align="center">
  <a href="https://www.npmjs.com/package/@pushengage/pushengage-react-native"><img src="https://img.shields.io/npm/v/@pushengage/pushengage-react-native.svg?style=flat-square" alt="npm version"/></a>
  <a href="https://www.npmjs.com/package/@pushengage/pushengage-react-native"><img src="https://img.shields.io/npm/dm/@pushengage/pushengage-react-native.svg?style=flat-square" alt="npm downloads"/></a>
  <a href="#"><img src="https://img.shields.io/badge/platform-Android%20%7C%20iOS-blue.svg?style=flat-square" alt="Platform"/></a>
  <a href="#"><img src="https://img.shields.io/badge/React%20Native-%3E%3D%200.78-61dafb.svg?style=flat-square" alt="React Native"/></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-green.svg?style=flat-square" alt="License"/></a>
</p>

---

## Why PushEngage?

PushEngage is a complete push notification platform that supports **web and mobile** from a single
dashboard. Unlike wiring up Firebase Cloud Messaging and APNs yourself, PushEngage gives you a full
marketing toolkit on top of reliable cross-platform delivery: audience segmentation, automated drip
campaigns, A/B testing, analytics, and a no-code campaign builder.

**Key features of the React Native SDK:**

- **Cross-Platform** -- single API for both Android and iOS
- **TypeScript Support** -- fully typed with TypeScript definitions
- **Rich Notifications** -- images, action buttons, custom sounds
- **Deep Linking** -- route users to specific screens via `onValueChanged` callback
- **Cold-Boot Taps** -- capture the notification an app was launched from via
  `getInitialNotification`
- **Audience Segmentation** -- static and dynamic segments based on user behavior
- **Triggered Campaigns** -- send notifications based on in-app events
- **Goal Tracking** -- measure conversions tied to notifications
- **Price Drop & Inventory Alerts** -- e-commerce trigger notifications
- **In-App Messaging** -- dashboard-configured in-app messages with custom trigger events and
  `onIAMCustomAction` callbacks
- **Subscriber Attributes** -- store custom key-value data per subscriber
- **New Architecture Ready** -- supports React Native's Turbo Modules

---

## Installation

```bash
npm install @pushengage/pushengage-react-native
# or
yarn add @pushengage/pushengage-react-native
```

### iOS: Swift Package Manager

From 1.2.0 the native PushEngage iOS SDK ships through Swift Package Manager only: CocoaPods trunk
became read-only on December 2, 2026, and iOS SDK 1.1.0 is the last version on it. This package adds
the SDK's Swift package to your Pods project with React Native's `spm_dependency`, so you still
install it with CocoaPods:

```bash
cd ios && pod install
```

Xcode downloads the package from GitHub on the first build. Any Podfile linkage works, so you don't
need to change your Podfile when upgrading from 1.1.0:

- React Native's default, without `use_frameworks!`
- `use_frameworks! :linkage => :static`, which React Native Firebase requires
- `use_frameworks! :linkage => :dynamic`

With Expo, the same goes for `useFrameworks` in
[`expo-build-properties`](https://docs.expo.dev/versions/latest/sdk/build-properties/). Without
dynamic frameworks, `pod install` prints an `[SPM] WARNING` that static linking "might cause linker
errors"; it is React Native's general warning, and the setups above build and run.

- **App target:** your `AppDelegate` can `import PushEngage` (Swift) or `@import PushEngage;`
  (Objective-C); the SDK comes with this package. Don't also add the PushEngage package to the app
  target, which would link a second copy. If an Objective-C `AppDelegate` fails with "include of
  non-modular header inside framework module", set **Allow Non-modular Includes In Framework
  Modules** (`CLANG_ALLOW_NON_MODULAR_INCLUDES_IN_FRAMEWORK_MODULES`) to `YES` for the app target.
- **Objective-C `AppDelegate` without dynamic frameworks:** if linking fails with
  `Undefined symbols` for `__swift_FORCE_LOAD_$_swiftCompatibility56`, add
  `$(DEVELOPER_DIR)/Toolchains/XcodeDefault.xctoolchain/usr/lib/swift/$(PLATFORM_NAME)` to the app
  target's **Library Search Paths**. This happens on Xcode 27 when the Metal Toolchain is installed:
  it points `TOOLCHAIN_DIR`, which React Native's template uses for Swift's libraries, at a
  toolchain without them. Apps with a Swift `AppDelegate` (React Native's template from 0.77) are
  not affected.
- **Notification Service and Content Extensions:** in Xcode choose **File > Add Package
  Dependencies**, enter `https://github.com/awesomemotive/pushengage-ios-sdk.git`, set **Dependency
  Rule** to **Exact Version** `1.3.0`, and add the **PushEngageExtension** product to each extension
  target. Remove `pod 'PushEngageExtension'` (and `pod 'PushEngage'`) from your `Podfile`: don't
  keep the SDK in CocoaPods for one target while another uses the Swift package.

> **Prerequisites:** Firebase project (Android) + Apple Developer account (iOS). See the
> [Getting Started Guide](https://www.pushengage.com/documentation/setting-up-react-native-app-push-notification-using-pushengage/)
> for platform-specific setup.

---

## Quick Start

### 1. Initialize the SDK

```tsx
import PushEngage from '@pushengage/pushengage-react-native'

// In your app initialization
PushEngage.setAppId('YOUR_APP_ID')
```

### 2. Request Permission & Subscribe

```tsx
const granted = await PushEngage.requestNotificationPermission()
if (granted) {
  await PushEngage.subscribe()
  console.log('Subscribed successfully')
}
```

### 3. Handle Deep Links & Cold-Boot Taps

```tsx
// Runtime taps (app in foreground or background)
PushEngage.onValueChanged(data => {
  console.log('Notification data:', data)
  // Navigate to the appropriate screen based on data
})

// Cold-boot tap (app launched from a terminated state) — call once on startup.
// On iOS this returns the launch notification and then drains (subsequent calls
// return null). On Android it resolves null, since cold-boot launches are
// delivered through the standard deep-link intent.
const initial = await PushEngage.getInitialNotification()
if (initial) {
  // Navigate based on initial.deepLink / initial.data
}
```

To see every notification tap, including the button that was tapped and the link the SDK opened, use
`onNotificationOpened`. Taps that happen before you subscribe (for example the tap that launched the
app) are kept, up to 32, and delivered when you first subscribe:

```tsx
const subscription = PushEngage.onNotificationOpened(opened => {
  // opened.actionType is 'opened' for a tap on the body, or 'taken' for an
  // action button (opened.actionId says which one). opened.url is the link of
  // the tapped body or button, or null, and opened.urlOpenedBySdk says whether
  // the SDK already opened it.
  console.log(`Tapped ${opened.notificationId}: ${opened.url}`)
})
// Later: subscription.remove()
```

Taps on sponsored notifications are not delivered.

### 4. Send a Goal Event

```tsx
await PushEngage.sendGoal({
  name: 'purchase_complete',
  count: 1,
  value: 49.99
})
```

### 5. In-App Messaging

In-app messages are configured on the PushEngage dashboard and sync to the device automatically once
`setAppId` is set — no push subscription or notification permission required. Fire a trigger event
to display campaigns configured with a matching custom trigger:

```tsx
// Parameters are optional and used for additional targeting. Values are
// compared as strings after native stringification (2 matches "2").
await PushEngage.triggerIAMEvent('onboarding_complete', {
  step: 'finished'
})
```

Message action buttons of type `open_url`, `dismiss`, and `request_notification_permission` are
handled by the SDK. Buttons configured with a `custom` action reach your JS code through
`onIAMCustomAction`:

```tsx
const subscription = PushEngage.onIAMCustomAction(({ actionId, parameters }) => {
  // parameters.action is the "Action name" entered for the button on the
  // dashboard — route on it. actionId is the button's internal key (e.g.
  // "t04B05"), generated by the dashboard; don't route on it.
  switch (parameters.action) {
    case 'open_offers':
      // navigate to your offers screen
      break
  }
})
// Later: subscription.remove()
```

To keep top and bottom banners clear of your own navigation (for example a tab bar), set extra space
in points on iOS and dp on Android. It applies to every banner until you call it again; `{}`
restores the standard layout. On Android values are rounded to whole dp and capped at half the
screen height:

```tsx
const applied = await PushEngage.setInAppMessageInsets({ bottom: 56 })
```

> **Android 13+ note:** if your campaigns use the `request_notification_permission` action, no
> host-app code is required. The SDK requests the permission through its own fragment (on
> `ComponentActivity` hosts) or an invisible helper activity, receives the system result itself, and
> subscribes the user automatically on grant — do **not** forward `onRequestPermissionsResult` to
> the SDK.

---

## API Overview

| Category             | Methods                                                                                                       |
| -------------------- | ------------------------------------------------------------------------------------------------------------- |
| **Setup**            | `setAppId`, `setEnvironment`, `getSdkVersion`, `setSmallIconResource`, `enableLogging`, `runConfigValidation` |
| **Permissions**      | `requestNotificationPermission`, `getNotificationPermissionStatus`                                            |
| **Subscription**     | `subscribe`, `unsubscribe`, `getSubscriptionStatus`, `getSubscriptionNotificationStatus`                      |
| **Subscriber Data**  | `getSubscriberId`, `getSubscriberDetails`, `getDeviceTokenHash`                                               |
| **Identity**         | `identify`, `logout`, `addProfileId`                                                                          |
| **Attributes**       | `addSubscriberAttributes`, `setSubscriberAttributes`, `getSubscriberAttributes`, `deleteSubscriberAttributes` |
| **Segments**         | `addSegment`, `removeSegment`, `addDynamicSegment`                                                            |
| **Events**           | `sendTriggerEvent`, `sendGoal`, `trackEvent`, `addAlert`                                                      |
| **Campaigns**        | `automatedNotification` (enable/disable)                                                                      |
| **In-App Messaging** | `triggerIAMEvent`, `setInAppMessageInsets`                                                                    |
| **Notifications**    | `setBadgeCount`, `getInitialNotification` (cold-boot)                                                         |
| **Logging**          | `setLogLevel` (Android), `setLogHandler` (Android)                                                            |
| **Listeners**        | `onValueChanged` (deep links), `onNotificationOpened` (every tap), `onFcmConfigError`, `onIAMCustomAction`    |

**Logging (Android).** `setLogLevel` sets how much the native SDK logs, from `'verbose'` to
`'none'`. `setLogHandler` sends the SDK's log lines to your JS code instead of logcat, for example
to forward them to your own crash reporter; pass `null` to go back to logcat. On iOS both resolve
`false` and `enableLogging` stays the only switch.

```tsx
await PushEngage.setLogLevel('info')
await PushEngage.setLogHandler(record => {
  // record.level, record.tag, record.message, and record.error (a stack trace or null)
  myLogger.log(`${record.level} ${record.tag}: ${record.message}`)
})
```

Full API reference:
[React Native SDK Public APIs](https://pushengage.com/api/mobile-sdk/react-native-sdk)

---

## Expo vs Bare Workflow

|                        | Bare Workflow                                                      | Expo (with dev client)                            |
| ---------------------- | ------------------------------------------------------------------ | ------------------------------------------------- |
| **Setup**              | Follow standard installation above                                 | Requires `expo-dev-client` for native modules     |
| **Firebase Config**    | Place `google-services.json` / `GoogleService-Info.plist` directly | Place config files manually after `expo prebuild` |
| **Native Code Access** | Full access to `ios/` and `android/`                               | Access via custom dev client build                |
| **Recommended For**    | Production apps needing full control                               | Teams already using Expo ecosystem                |

> **Note:** Expo Go does not support custom native modules. You must use a
> [development build](https://docs.expo.dev/develop/development-builds/introduction/) to test
> PushEngage with Expo.

---

## Example Project

The **`example/`** directory contains a complete React Native app demonstrating:

- Push notification setup and permission handling
- Subscription and subscriber details
- Trigger campaigns
- Alert entries (price drop / inventory)
- Goal tracking
- In-app messaging (trigger events, custom-action logging, database-state viewer)
- Cold-boot notification capture and badge management

The example's iOS app uses dynamic frameworks and gets the iOS SDK (and `PushEngageExtension` for
its extensions) through Swift Package Manager. To run the example:

```bash
cd example
yarn install
# iOS
cd ios && pod install && cd ..
yarn ios
# Android
yarn android
```

---

## Documentation

- [Getting Started Guide](https://www.pushengage.com/documentation/setting-up-react-native-app-push-notification-using-pushengage/)
  -- step-by-step setup for Android and iOS
- [React Native SDK API Reference](https://pushengage.com/api/mobile-sdk/react-native-sdk) --
  complete API docs
- [PushEngage Dashboard](https://app.pushengage.com) -- manage campaigns and analytics

---

## Requirements

| Requirement  | Minimum            |
| ------------ | ------------------ |
| React Native | 0.78+              |
| iOS          | 15.1+              |
| Android      | 5.0+ (API 21)      |
| Node.js      | 18+                |
| Firebase     | Required (Android) |
| APNs         | Required (iOS)     |

### React Native 0.78 to 0.83.4 with Xcode 26.4 or later

React Native before 0.83.5 bundles `fmt` 11, whose `consteval` code Xcode 26.4 and later (Apple
clang 21) reject, so the iOS build fails inside React Native itself with
`call to consteval function ... is not a constant expression`, with or without PushEngage. React
Native 0.83.5 and later ship `fmt` 12 and are not affected. On an older version, add this at the
start of the `post_install` block in `ios/Podfile`, then run `pod install` again:

```ruby
post_install do |installer|
  # fmt 11 (React Native < 0.83.5) vs Xcode 26.4+: turn off its consteval checks.
  fmt_base = File.join(installer.sandbox.root, 'fmt', 'include', 'fmt', 'base.h')
  if File.exist?(fmt_base) && File.read(fmt_base).include?('#  define FMT_USE_CONSTEVAL 1')
    File.chmod(0644, fmt_base)
    File.write(fmt_base, File.read(fmt_base).gsub('#  define FMT_USE_CONSTEVAL 1', '#  define FMT_USE_CONSTEVAL 0'))
  end

  # ...the rest of your post_install, e.g. react_native_post_install(...)
end
```

A `-DFMT_USE_CONSTEVAL=0` build setting does not work: `fmt` 11 redefines it.

---

## Support

Having trouble? We're here to help.

- **Issues & Bugs** --
  [Open a GitHub issue](https://github.com/awesomemotive/pushengage-react-native/issues)
- **General Support** -- Contact us from your [PushEngage dashboard](https://app.pushengage.com) or
  email [care@pushengage.com](mailto:care@pushengage.com)

---

## License

MIT -- see [LICENSE](LICENSE) for details.
