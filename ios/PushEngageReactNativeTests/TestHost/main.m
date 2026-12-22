// Minimal app host for the bridge's unit tests. The iOS 27 SDK refuses to
// launch an app without a UIScene life cycle, and the host CocoaPods
// generates for `requires_app_host` has none, so every test run crashed
// before the first test. This host declares a scene manifest (see the
// TestHost app spec in pushengage-react-native.podspec) and does nothing else.

#import <UIKit/UIKit.h>

@interface PETestHostAppDelegate : UIResponder <UIApplicationDelegate>
@end

@implementation PETestHostAppDelegate
@end

@interface PETestHostSceneDelegate : UIResponder <UIWindowSceneDelegate>
@property(nonatomic, strong) UIWindow *window;
@end

@implementation PETestHostSceneDelegate

- (void)scene:(UIScene *)scene
    willConnectToSession:(UISceneSession *)session
                 options:(UISceneConnectionOptions *)connectionOptions {
  if (![scene isKindOfClass:[UIWindowScene class]]) {
    return;
  }
  self.window = [[UIWindow alloc] initWithWindowScene:(UIWindowScene *)scene];
  self.window.rootViewController = [UIViewController new];
  [self.window makeKeyAndVisible];
}

@end

int main(int argc, char *argv[]) {
  @autoreleasepool {
    return UIApplicationMain(argc, argv, nil,
                             NSStringFromClass([PETestHostAppDelegate class]));
  }
}
