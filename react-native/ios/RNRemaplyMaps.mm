// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

#import "RNRemaplyMaps.h"
#import "RNRemaplySwift.h"

/// The native module (src/specs/NativeRemaplyMaps.ts), for the New and the old architecture. The
/// work is in RNRemaplyMapsImpl.swift.
@implementation RNRemaplyMaps

RCT_EXPORT_MODULE(RNRemaplyMaps)

+ (BOOL)requiresMainQueueSetup
{
  return NO;
}

// The SDK's controllers and Core Location live on the main thread.
- (dispatch_queue_t)methodQueue
{
  return dispatch_get_main_queue();
}

RCT_EXPORT_SYNCHRONOUS_TYPED_METHOD(NSString *, getVersion)
{
  return [RNRemaplyMapsImpl sdkVersion];
}

RCT_EXPORT_SYNCHRONOUS_TYPED_METHOD(NSNumber *, isConfigured)
{
  return @([RNRemaplyMapsImpl isConfigured]);
}

RCT_EXPORT_METHOD(configure : (NSString *)apiKey apiBaseUrl : (NSString *)apiBaseUrl resolve : (RCTPromiseResolveBlock)
                      resolve reject : (RCTPromiseRejectBlock)reject)
{
  NSString *error = [RNRemaplyMapsImpl configureWithApiKey:apiKey apiBaseUrl:apiBaseUrl];
  if (error != nil) {
    reject(@"invalid_request", error, nil);
  } else {
    resolve(nil);
  }
}

RCT_EXPORT_METHOD(search : (NSString *)requestJson resolve : (RCTPromiseResolveBlock)
                      resolve reject : (RCTPromiseRejectBlock)reject)
{
  [RNRemaplyMapsImpl search:requestJson
      resolve:^(NSString *json) { resolve(json); }
      reject:^(NSString *code, NSString *message) { reject(code, message, nil); }];
}

RCT_EXPORT_METHOD(nearby : (NSString *)requestJson resolve : (RCTPromiseResolveBlock)
                      resolve reject : (RCTPromiseRejectBlock)reject)
{
  [RNRemaplyMapsImpl nearby:requestJson
      resolve:^(NSString *json) { resolve(json); }
      reject:^(NSString *code, NSString *message) { reject(code, message, nil); }];
}

RCT_EXPORT_METHOD(autocomplete : (NSString *)requestJson resolve : (RCTPromiseResolveBlock)
                      resolve reject : (RCTPromiseRejectBlock)reject)
{
  [RNRemaplyMapsImpl autocomplete:requestJson
      resolve:^(NSString *json) { resolve(json); }
      reject:^(NSString *code, NSString *message) { reject(code, message, nil); }];
}

RCT_EXPORT_METHOD(categories : (RCTPromiseResolveBlock)resolve reject : (RCTPromiseRejectBlock)reject)
{
  [RNRemaplyMapsImpl categoriesWithResolve:^(NSString *json) { resolve(json); }
      reject:^(NSString *code, NSString *message) { reject(code, message, nil); }];
}

RCT_EXPORT_METHOD(areaOutline : (NSString *)areaId resolve : (RCTPromiseResolveBlock)
                      resolve reject : (RCTPromiseRejectBlock)reject)
{
  [RNRemaplyMapsImpl areaOutline:areaId
      resolve:^(NSString *json) { resolve(json); }
      reject:^(NSString *code, NSString *message) { reject(code, message, nil); }];
}

RCT_EXPORT_METHOD(route : (NSString *)requestJson resolve : (RCTPromiseResolveBlock)
                      resolve reject : (RCTPromiseRejectBlock)reject)
{
  [RNRemaplyMapsImpl route:requestJson
      resolve:^(NSString *json) { resolve(json); }
      reject:^(NSString *code, NSString *message) { reject(code, message, nil); }];
}

RCT_EXPORT_METHOD(requestLocationPermission : (RCTPromiseResolveBlock)resolve reject : (RCTPromiseRejectBlock)reject)
{
  [RNRemaplyMapsImpl requestLocationPermission:^(BOOL granted) { resolve(@(granted)); }];
}

#ifdef RCT_NEW_ARCH_ENABLED
- (std::shared_ptr<facebook::react::TurboModule>)getTurboModule:
    (const facebook::react::ObjCTurboModule::InitParams &)params
{
  return std::make_shared<facebook::react::NativeRemaplyMapsSpecJSI>(params);
}
#endif

@end
