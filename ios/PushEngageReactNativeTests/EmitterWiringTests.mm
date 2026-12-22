#import <XCTest/XCTest.h>

#import "PushengageReactNative.h"

#include <string>
#include <vector>

// The Swift module's generated header is not on the test target's search
// path; declare the one @objc method the test drives.
@interface NSObject (PushEngageReactNativeTesting)
- (void)triggerCallbackWithMessage:(NSDictionary *)message;
@end

// React Native installs the codegen event emitter only after the module's
// -init returns. Notification opens the SDK flushes before that must stay
// buffered: emitting into the still-empty std::function aborts the app with
// std::bad_function_call (two opens queued before JS first loads the module).
@interface EmitterWiringTests : XCTestCase
@end

@implementation EmitterWiringTests

- (id)swiftModuleOf:(PushengageReactNative *)module {
  return [module valueForKey:@"pushengageModule"];
}

- (void)test_opensBeforeEmitterInstalled_areBufferedNotEmitted {
  PushengageReactNative *module = [[PushengageReactNative alloc] init];
  id swiftModule = [self swiftModuleOf:module];

  // Two opens before React Native installs the emitter. With the callback
  // wired in -init, they go straight to the empty emitter and abort the
  // test process.
  [swiftModule triggerCallbackWithMessage:@{@"deepLink" : @"app://first"}];
  [swiftModule triggerCallbackWithMessage:@{@"deepLink" : @"app://second"}];

  std::vector<std::string> names;
  NSMutableArray *values = [NSMutableArray array];
  EventEmitterCallbackWrapper *wrapper = [EventEmitterCallbackWrapper new];
  wrapper->_eventEmitterCallback = [&](const std::string &name, id value) {
    names.push_back(name);
    [values addObject:value];
  };
  [module setEventEmitterCallback:wrapper];

  // The second open replays once the emitter exists; the first stays in the
  // initial-notification slot for getInitialNotification.
  XCTAssertEqual(names.size(), 1u);
  XCTAssertEqual(names[0], std::string("onValueChanged"));
  XCTAssertEqualObjects(values.firstObject[@"deepLink"], @"app://second");
}

@end
