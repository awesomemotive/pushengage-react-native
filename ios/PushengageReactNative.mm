#import "PushengageReactNative.h"
#import "generated/RNPushengageReactNativeSpec/RNPushengageReactNativeSpec.h"
// The Swift header sits in the framework when the app uses `use_frameworks!`
// (required for the iOS SDK's Swift package), and next to the sources otherwise.
#if __has_include(<pushengage_react_native/pushengage_react_native-Swift.h>)
#import <pushengage_react_native/pushengage_react_native-Swift.h>
#else
#import "pushengage_react_native-Swift.h"
#endif

@implementation PushengageReactNative {
  PushEngageReactNative *pushengageModule;
}

- (instancetype)init {
  self = [super init];
  if (self) {
    pushengageModule = [[PushEngageReactNative alloc] init];
  }
  return self;
}

// React Native installs the event emitter only after -init returns. Wiring
// the callbacks in -init let MessageBuffer replay queued notification opens
// (the SDK flushes them synchronously when the open handler is set) into an
// empty emitter, which aborts the app with std::bad_function_call. Until
// this runs, MessageBuffer keeps deliveries queued.
- (void)setEventEmitterCallback:
    (EventEmitterCallbackWrapper *)eventEmitterCallbackWrapper {
  [super setEventEmitterCallback:eventEmitterCallbackWrapper];

  __weak __typeof(self) weakSelf = self;
  [pushengageModule setCallbackWithCallback:^(
                        NSDictionary<NSString *, NSString *> *_Nonnull data) {
    [weakSelf emitOnValueChanged:(data)];
  }];

  [pushengageModule
      setIAMCustomActionCallbackWithCallback:^(
          NSDictionary<NSString *, id> *_Nonnull data) {
        [weakSelf emitOnIAMCustomAction:(data)];
      }];

  // Taps are only forwarded once JS calls
  // setNotificationOpenedListenerEnabled(true), after its first listener.
  [pushengageModule
      setNotificationOpenedCallbackWithCallback:^(
          NSDictionary<NSString *, id> *_Nonnull data) {
        [weakSelf emitOnNotificationOpened:(data)];
      }];
}

RCT_EXPORT_MODULE()

- (std::shared_ptr<facebook::react::TurboModule>)getTurboModule:
    (const facebook::react::ObjCTurboModule::InitParams &)params {
  return std::make_shared<facebook::react::NativePushengageReactNativeSpecJSI>(
      params);
}

- (void)addAlert:(NSDictionary *)alert
         resolve:(RCTPromiseResolveBlock)resolve
          reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule addAlert:alert resolve:resolve reject:reject];
}

- (void)addDynamicSegment:(NSArray *)segments
                  resolve:(RCTPromiseResolveBlock)resolve
                   reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule addDynamicSegment:segments resolve:resolve reject:reject];
}

- (void)addProfileId:(NSString *)profileId
             resolve:(RCTPromiseResolveBlock)resolve
              reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule addProfileId:profileId resolve:resolve reject:reject];
}

- (void)addSegment:(NSArray *)segments
           resolve:(RCTPromiseResolveBlock)resolve
            reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule addSegment:segments resolve:resolve reject:reject];
}

- (void)addSubscriberAttributes:(NSDictionary *)attributes
                        resolve:(RCTPromiseResolveBlock)resolve
                         reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule addSubscriberAttributes:attributes
                                    resolve:resolve
                                     reject:reject];
}

- (void)automatedNotification:(BOOL)status
                      resolve:(RCTPromiseResolveBlock)resolve
                       reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule automatedNotification:status resolve:resolve reject:reject];
}

- (void)deleteSubscriberAttributes:(NSArray *)attributes
                           resolve:(RCTPromiseResolveBlock)resolve
                            reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule deleteSubscriberAttributes:attributes
                                       resolve:resolve
                                        reject:reject];
}

- (void)enableLogging:(BOOL)shouldEnable {
  [pushengageModule enableLogging:shouldEnable];
}

- (void)setBadgeCount:(double)count {
  [pushengageModule setBadgeCount:count];
}

- (void)getDeviceTokenHash:(RCTPromiseResolveBlock)resolve
                    reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule getDeviceTokenHashWithResolve:resolve reject:reject];
}

- (NSString *)getSdkVersion {
  return [pushengageModule getSdkVersion];
}

- (void)getSubscriberAttributes:(RCTPromiseResolveBlock)resolve
                         reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule getSubscriberAttributesWithResolve:resolve reject:reject];
}

- (void)getSubscriberDetails:(NSArray *_Nullable)values
                     resolve:(RCTPromiseResolveBlock)resolve
                      reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule getSubscriberDetails:values resolve:resolve reject:reject];
}

- (void)removeSegment:(NSArray *)segments
              resolve:(RCTPromiseResolveBlock)resolve
               reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule removeSegment:segments resolve:resolve reject:reject];
}

- (void)requestNotificationPermission:(RCTPromiseResolveBlock)resolve
                               reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule requestNotificationPermissionWithResolve:resolve
                                                      reject:reject];
}

- (NSString *)getNotificationPermissionStatus {
  return [pushengageModule getNotificationPermissionStatus];
}

- (void)getInitialNotification:(RCTPromiseResolveBlock)resolve
                        reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule getInitialNotificationWithResolve:resolve reject:reject];
}

- (void)getSubscriptionStatus:(RCTPromiseResolveBlock)resolve
                       reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule getSubscriptionStatusWithResolve:resolve reject:reject];
}

- (void)getSubscriptionNotificationStatus:(RCTPromiseResolveBlock)resolve
                                   reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule getSubscriptionNotificationStatusWithResolve:resolve
                                                          reject:reject];
}

- (void)getSubscriberId:(RCTPromiseResolveBlock)resolve
                 reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule getSubscriberIdWithResolve:resolve reject:reject];
}

- (void)unsubscribe:(RCTPromiseResolveBlock)resolve
             reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule unsubscribeWithResolve:resolve reject:reject];
}

- (void)subscribe:(RCTPromiseResolveBlock)resolve
           reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule subscribeWithResolve:resolve reject:reject];
}

- (void)sendGoal:(NSDictionary *)goal
         resolve:(RCTPromiseResolveBlock)resolve
          reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule sendGoal:goal resolve:resolve reject:reject];
}

- (void)sendTriggerEvent:(NSDictionary *)trigger
                 resolve:(RCTPromiseResolveBlock)resolve
                  reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule sendTriggerEvent:trigger resolve:resolve reject:reject];
}

- (void)setAppId:(NSString *)appId {
  [pushengageModule setAppId:appId];
}

- (void)setEnvironment:(NSString *)environment {
  [pushengageModule setEnvironment:environment];
}

- (void)setSmallIconResource:(NSString *)resourceName
                     resolve:(RCTPromiseResolveBlock)resolve
                      reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule setSmallIconResource:resourceName
                                 resolve:resolve
                                  reject:reject];
}

- (void)setSubscriberAttributes:(NSDictionary *)attributes
                        resolve:(RCTPromiseResolveBlock)resolve
                         reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule setSubscriberAttributes:attributes
                                    resolve:resolve
                                     reject:reject];
}

- (void)identify:(NSDictionary *)fields
         resolve:(RCTPromiseResolveBlock)resolve
          reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule identify:fields resolve:resolve reject:reject];
}

- (void)logout:(NSArray *_Nullable)fieldNames
       resolve:(RCTPromiseResolveBlock)resolve
        reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule logout:fieldNames resolve:resolve reject:reject];
}

- (void)trackEvent:(NSDictionary *)event
           resolve:(RCTPromiseResolveBlock)resolve
            reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule trackEvent:event resolve:resolve reject:reject];
}

- (void)runConfigValidation:(NSString *)senderId
                  projectId:(NSString *)projectId
                    resolve:(RCTPromiseResolveBlock)resolve
                     reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule runConfigValidation:senderId
                              projectId:projectId
                                resolve:resolve
                                 reject:reject];
}

- (void)setFcmConfigErrorListenerEnabled:(BOOL)enabled {
  [pushengageModule setFcmConfigErrorListenerEnabled:enabled];
}

- (void)setIAMCustomActionHandlerEnabled:(BOOL)enabled {
  [pushengageModule setIAMCustomActionHandlerEnabled:enabled];
}

- (void)triggerIAMEvent:(NSString *)eventName
             parameters:(NSDictionary *_Nullable)parameters
                resolve:(RCTPromiseResolveBlock)resolve
                 reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule triggerIAMEvent:eventName
                         parameters:parameters
                            resolve:resolve
                             reject:reject];
}

- (void)setNotificationOpenedListenerEnabled:(BOOL)enabled {
  [pushengageModule setNotificationOpenedListenerEnabled:enabled];
}

- (void)setLogLevel:(NSString *)level
            resolve:(RCTPromiseResolveBlock)resolve
             reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule setLogLevel:level resolve:resolve reject:reject];
}

- (void)setLogHandlerEnabled:(BOOL)enabled
                     resolve:(RCTPromiseResolveBlock)resolve
                      reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule setLogHandlerEnabled:enabled resolve:resolve reject:reject];
}

- (void)setInAppMessageInsets:(double)top
                       bottom:(double)bottom
                      resolve:(RCTPromiseResolveBlock)resolve
                       reject:(RCTPromiseRejectBlock)reject {
  [pushengageModule setInAppMessageInsets:top
                                   bottom:bottom
                                  resolve:resolve
                                   reject:reject];
}

@end
