require "json"

package = JSON.parse(File.read(File.join(__dir__, "package.json")))
folly_compiler_flags = '-DFOLLY_NO_CONFIG -DFOLLY_MOBILE=1 -DFOLLY_USE_LIBCPP=1 -Wno-comma -Wno-shorten-64-to-32'

Pod::Spec.new do |s|
  s.name         = "pushengage-react-native"
  s.version      = package["version"]
  s.summary      = package["description"]
  s.homepage     = package["homepage"]
  s.license      = package["license"]
  s.authors      = package["author"]

  s.platforms    = { :ios => min_ios_version_supported }
  s.source       = { :git => "https://github.com/awesomemotive/pushengage-react-native.git", :tag => "#{s.version}" }
  s.private_header_files = "ios/**/*.h"

  s.source_files = "ios/**/*.{h,m,mm,cpp,swift}"
  # Test files live under ios/PushEngageReactNativeTests/ but the glob above
  # picks them up too. Exclude them from the main module so the test_spec
  # below owns them exclusively.
  s.exclude_files = "ios/PushEngageReactNativeTests/**/*"

  # PushEngage iOS SDK 1.2.0 and later ship through Swift Package Manager only
  # (CocoaPods trunk is read-only from December 2, 2026; 1.1.0 is the last
  # version there). React Native's spm_dependency adds the package to this pod
  # target in the Pods project. It works with any Podfile linkage (none, static
  # or dynamic frameworks); see the README.
  spm_dependency(s,
    url: 'https://github.com/awesomemotive/pushengage-ios-sdk.git',
    requirement: { kind: 'exactVersion', version: '1.3.0' },
    products: ['PushEngage']
  )

  # App host for the test spec (iOS 27 requires a UIScene life cycle). Only
  # built when a Podfile opts in with `:appspecs => ['TestHost']`.
  s.app_spec 'TestHost' do |app_spec|
    app_spec.source_files = 'ios/PushEngageReactNativeTests/TestHost/*.m'
    # It links React Native's static C++ libraries.
    app_spec.libraries = 'c++'
    app_spec.info_plist = {
      'UIApplicationSceneManifest' => {
        'UIApplicationSupportsMultipleScenes' => false,
        'UISceneConfigurations' => {
          'UIWindowSceneSessionRoleApplication' => [
            {
              'UISceneConfigurationName' => 'Default Configuration',
              'UISceneDelegateClassName' => 'PETestHostSceneDelegate'
            }
          ]
        }
      }
    }
  end

  # Unit-test target. Tests live under ios/PushEngageReactNativeTests/ and
  # exercise the bridge's pure-logic surface (MessageBuffer, Mappers, argument
  # validation rejection paths). Run from the example app workspace:
  #   xcodebuild test -workspace example/ios/PushengageReactNativeExample.xcworkspace \
  #     -scheme pushengage-react-native-Unit-Tests \
  #     -destination 'platform=iOS Simulator,name=iPhone 16'
  s.test_spec 'Tests' do |test_spec|
    test_spec.source_files = 'ios/PushEngageReactNativeTests/**/*.{swift,mm}'
    # Tests instantiate PushEngageReactNative which internally calls
    # PushEngage.setNotificationOpenHandler. The SDK reaches into
    # UNUserNotificationCenter.current() during that path, which requires a
    # real app bundle, so the tests run inside the TestHost app spec above.
    test_spec.requires_app_host = true
    # The generated host has no UIScene life cycle, which the iOS 27 SDK
    # requires at launch; use the scene-based TestHost app spec instead.
    test_spec.app_host_name = 'pushengage-react-native/TestHost'
    test_spec.dependency 'pushengage-react-native/TestHost'
    # CocoaPods doesn't include the XCTest framework search path on test_spec
    # targets by default; add it so `import XCTest` resolves.
    test_spec.pod_target_xcconfig = {
      'FRAMEWORK_SEARCH_PATHS' => '$(inherited) $(PLATFORM_DIR)/Developer/Library/Frameworks',
      # With an app spec as host, CocoaPods leaves React Native's dynamic
      # frameworks to the host, but the bundle's own copy of the bridge
      # references JSI symbols from them, so link them here too. These
      # frameworks exist only with React Native's prebuilt core, which the
      # example app (0.86) uses: on 0.78-0.80 (no prebuilt core) or a
      # from-source build the test target fails to link. Apps installing the pod are not
      # affected, since the test spec is built only when a Podfile opts in.
      'OTHER_LDFLAGS' => '$(inherited) -framework "React" -framework "ReactNativeDependencies" -framework "hermesvm" -l"c++"',
      'LD_RUNPATH_SEARCH_PATHS' => '$(inherited) @executable_path/Frameworks @loader_path/Frameworks'
    }
  end

  # Use install_modules_dependencies helper to install the dependencies if React Native version >=0.71.0.
  # See https://github.com/facebook/react-native/blob/febf6b7f33fdb4904669f99d795eba4c0f95d7bf/scripts/cocoapods/new_architecture.rb#L79.
  if respond_to?(:install_modules_dependencies, true)
    install_modules_dependencies(s)
  else
    s.dependency "React-Core"

    # Don't install the dependencies when we run `pod install` in the old architecture.
    if ENV['RCT_NEW_ARCH_ENABLED'] == '1' then
      s.compiler_flags = folly_compiler_flags + " -DRCT_NEW_ARCH_ENABLED=1"
      s.pod_target_xcconfig    = {
          "HEADER_SEARCH_PATHS" => "\"$(PODS_ROOT)/boost\" \"$(PODS_TARGET_SRCROOT)/ios/generated/RNPushengageReactNativeSpec\"",
          "OTHER_CPLUSPLUSFLAGS" => "-DFOLLY_NO_CONFIG -DFOLLY_MOBILE=1 -DFOLLY_USE_LIBCPP=1",
          "CLANG_CXX_LANGUAGE_STANDARD" => "c++17"
      }
      s.dependency "React-Codegen"
      s.dependency "RCT-Folly"
      s.dependency "RCTRequired"
      s.dependency "RCTTypeSafety"
      s.dependency "ReactCommon/turbomodule/core"
    end
  end
end
